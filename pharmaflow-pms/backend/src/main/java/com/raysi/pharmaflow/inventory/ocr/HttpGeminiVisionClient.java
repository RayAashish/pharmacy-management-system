package com.raysi.pharmaflow.inventory.ocr;

import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class HttpGeminiVisionClient implements GeminiVisionClient {

    private static final String GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta/models/";
    private static final List<String> MODEL_FALLBACK_ORDER = List.of(
            "gemini-2.5-flash",
            "gemini-3.5-flash",
            "gemini-3-flash-preview",
            "gemini-2.5-flash-lite"
    );
    private static final String EXTRACTION_PROMPT = """
            You are a clinical pharmacy wholesale purchase invoice parser.
            Extract header details and EVERY medicine line item accurately into strict JSON matching the schema.
            Rules:
            - Multi-line item cells: Line 1 is the medicine brand & strength (rawMedicineName). Subsequent wrapped lines inside the Item cell contain generic salt (genericSaltGuess) and manufacturer (manufacturerGuess, e.g. Zydus Lifesciences, Sun Pharma, Helix Clinical). NEVER treat a wrapped salt or manufacturer line as a separate item row!
            - Normalize expiryDate to YYYY-MM-DD (if invoice says MM/YY or MM/YYYY like 08/27, use the last day of that month, e.g. 2027-08-31).
            - Normalize invoiceDate to YYYY-MM-DD when readable.
            - Use numbers (not strings) for quantities, rates, discounts, taxes, and totals.
            - If Pack column shows 1x10 or 1x15, set unitsPerPack to 10 or 15 cleanly.
            - Never invent medicine lines not visible in the document.
            """;

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public HttpGeminiVisionClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public InvoiceOcrDtos.GeminiExtractedInvoice extractFromImages(
            String apiKey,
            String model,
            List<byte[]> imageBytesList,
            String mimeType,
            @Nullable String digitalHintText
    ) {
        List<Map<String, Object>> parts = new ArrayList<>();
        String prompt = digitalHintText != null && !digitalHintText.isBlank()
                ? EXTRACTION_PROMPT + "\nAdditional OCR text hint:\n" + digitalHintText
                : EXTRACTION_PROMPT;
        parts.add(Map.of("text", prompt));
        for (byte[] bytes : imageBytesList) {
            parts.add(Map.of(
                    "inlineData",
                    Map.of(
                            "mimeType", mimeType,
                            "data", Base64.getEncoder().encodeToString(bytes)
                    )
            ));
        }
        return invokeGenerateContent(apiKey, model, parts);
    }

    @Override
    public InvoiceOcrDtos.GeminiExtractedInvoice extractFromDigitalText(
            String apiKey,
            String model,
            String extractedPdfText
    ) {
        List<Map<String, Object>> parts = List.of(
                Map.of("text", EXTRACTION_PROMPT + "\n\nWholesale Invoice Document Text:\n" + extractedPdfText)
        );
        return invokeGenerateContent(apiKey, model, parts);
    }

    @Override
    public InvoiceOcrDtos.AiScannerTestResponse testKey(String apiKey, String model, String source) {
        try {
            List<String> candidates = candidateModels(model);
            String bodyJson = objectMapper.writeValueAsString(Map.of(
                    "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", "Reply OK")))),
                    "generationConfig", Map.of("temperature", 0.0, "maxOutputTokens", 8)
            ));
            String safeKey = URLEncoder.encode(apiKey.trim(), StandardCharsets.UTF_8);

            HttpResponse<String> lastResponse = null;
            int firstFailureStatus = 0;
            String requestedModel = candidates.getFirst();
            for (String candidate : candidates) {
                String safeModel = URLEncoder.encode(candidate, StandardCharsets.UTF_8);
                URI uri = URI.create(GEMINI_BASE + safeModel + ":generateContent?key=" + safeKey);
                HttpRequest request = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(10))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(bodyJson))
                        .build();
                try {
                    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                    if (response.statusCode() >= 200 && response.statusCode() < 300) {
                        String note;
                        if (candidate.equals(requestedModel)) {
                            note = "Gemini API verified cleanly for " + candidate + " (" + source + ").";
                        } else if (firstFailureStatus == 404) {
                            note = "Key verified via " + candidate + " (" + source + "). Note: '" + requestedModel + "' is deprecated for new keys — switch model to " + candidate + ".";
                        } else {
                            note = "Key verified via fallback model " + candidate + " (" + source + "; '" + requestedModel + "' was busy/timed out).";
                        }
                        return new InvoiceOcrDtos.AiScannerTestResponse(true, source, candidate, note);
                    }
                    lastResponse = response;
                    if (firstFailureStatus == 0) {
                        firstFailureStatus = response.statusCode();
                    }
                    if (!isRetryableModelStatus(response.statusCode())) {
                        break;
                    }
                } catch (HttpTimeoutException timeoutEx) {
                    if (firstFailureStatus == 0) {
                        firstFailureStatus = 504;
                    }
                }
            }

            if (lastResponse == null && firstFailureStatus == 504) {
                return new InvoiceOcrDtos.AiScannerTestResponse(
                        false,
                        source,
                        model,
                        "Gemini API requests timed out across all fallback models. Check your internet connection."
                );
            }
            int status = lastResponse != null ? lastResponse.statusCode() : 500;
            String detail = extractGoogleErrorMessage(lastResponse != null ? lastResponse.body() : null);
            return new InvoiceOcrDtos.AiScannerTestResponse(
                    false,
                    source,
                    model,
                    "Gemini rejected API check (HTTP " + status + ")" + (detail != null ? ": " + detail : ". Verify your Google AI Studio key.")
            );
        } catch (Exception ex) {
            return new InvoiceOcrDtos.AiScannerTestResponse(
                    false,
                    source,
                    model,
                    "Unable to reach Gemini API: " + ex.getMessage()
            );
        }
    }

    private InvoiceOcrDtos.GeminiExtractedInvoice invokeGenerateContent(
            String apiKey,
            String model,
            List<Map<String, Object>> parts
    ) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("contents", List.of(Map.of("role", "user", "parts", parts)));
            body.put("generationConfig", Map.of(
                    "temperature", 0.1,
                    "responseMimeType", "application/json",
                    "responseSchema", buildResponseSchema()
            ));

            String payloadJson = objectMapper.writeValueAsString(body);
            String safeKey = URLEncoder.encode(apiKey.trim(), StandardCharsets.UTF_8);

            HttpResponse<String> lastFailure = null;
            boolean timedOut = false;
            for (String candidate : candidateModels(model)) {
                String safeModel = URLEncoder.encode(candidate, StandardCharsets.UTF_8);
                HttpRequest request = HttpRequest.newBuilder(URI.create(GEMINI_BASE + safeModel + ":generateContent?key=" + safeKey))
                        .timeout(Duration.ofSeconds(25))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(payloadJson))
                        .build();

                try {
                    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                    if (response.statusCode() >= 200 && response.statusCode() < 300) {
                        JsonNode root = objectMapper.readTree(response.body());
                        JsonNode textNode = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
                        if (textNode.isMissingNode() || textNode.asString().isBlank()) {
                            throw new BusinessRuleException("GEMINI_EMPTY_RESPONSE", "Gemini returned an empty extraction response.");
                        }
                        return parseExtractedInvoiceJson(textNode.asString());
                    }
                    lastFailure = response;
                    if (!isRetryableModelStatus(response.statusCode())) {
                        break;
                    }
                } catch (HttpTimeoutException timeoutEx) {
                    timedOut = true;
                }
            }

            if (lastFailure == null && timedOut) {
                throw new BusinessRuleException(
                        "GEMINI_TIMEOUT",
                        "Gemini extraction timed out across active models. Retry in a few seconds."
                );
            }
            int status = lastFailure != null ? lastFailure.statusCode() : 500;
            String detail = extractGoogleErrorMessage(lastFailure != null ? lastFailure.body() : null);
            throw new BusinessRuleException(
                    "GEMINI_API_ERROR",
                    "Gemini extraction failed (HTTP " + status + ")" + (detail != null ? ": " + detail : ". Check your API key in Store & Backups -> AI Invoice Scanner.")
            );
        } catch (BusinessRuleException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessRuleException("GEMINI_REQUEST_FAILED", "Gemini vision request failed: " + ex.getMessage());
        }
    }

    private static List<String> candidateModels(String preferredModel) {
        Set<String> ordered = new LinkedHashSet<>();
        if (preferredModel != null && !preferredModel.isBlank()) {
            ordered.add(preferredModel.trim());
        }
        ordered.addAll(MODEL_FALLBACK_ORDER);
        return List.copyOf(ordered);
    }

    private static boolean isRetryableModelStatus(int statusCode) {
        return statusCode == 404 || statusCode == 429 || statusCode == 503;
    }

    private @Nullable String extractGoogleErrorMessage(@Nullable String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }
        try {
            JsonNode errMsg = objectMapper.readTree(responseBody).path("error").path("message");
            String msg = errMsg.asString("").trim();
            return msg.isEmpty() ? null : (msg.length() > 220 ? msg.substring(0, 220) + "..." : msg);
        } catch (Exception ex) {
            return null;
        }
    }

    private InvoiceOcrDtos.GeminiExtractedInvoice parseExtractedInvoiceJson(String rawJson) {
        JsonNode node = objectMapper.readTree(stripMarkdownFences(rawJson));
        List<InvoiceOcrDtos.GeminiExtractedLine> lines = new ArrayList<>();
        JsonNode arr = node.path("lineItems");
        if (arr.isArray()) {
            for (JsonNode item : arr) {
                lines.add(new InvoiceOcrDtos.GeminiExtractedLine(
                        optString(item.get("rawMedicineName"), "Unknown Medicine"),
                        nullableString(item.get("genericSaltGuess")),
                        nullableString(item.get("dosageFormGuess")),
                        nullableString(item.get("batchNumber")),
                        nullableString(item.get("expiryDate")),
                        Math.max(0, optInt(item.get("packQuantity"), 0)),
                        Math.max(0, optInt(item.get("freePackQuantity"), 0)),
                        Math.max(1, optInt(item.get("unitsPerPack"), 10)),
                        nullableDecimal(item.get("mrpPerPack")),
                        nullableDecimal(item.get("purchaseRatePerPack")),
                        nullableDecimal(item.get("discountPercent")),
                        nullableDecimal(item.get("taxRatePercent")),
                        nullableDecimal(item.get("printedLineTotal")),
                        nullableString(item.get("manufacturerGuess"))
                ));
            }
        }
        return new InvoiceOcrDtos.GeminiExtractedInvoice(
                nullableString(node.get("supplierName")),
                nullableString(node.get("supplierInvoiceNumber")),
                nullableString(node.get("invoiceDate")),
                nullableDecimal(node.get("printedGrandTotal")),
                lines
        );
    }

    private static String stripMarkdownFences(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
        }
        return trimmed.trim();
    }

    private static Map<String, Object> buildResponseSchema() {
        Map<String, Object> lineProps = new LinkedHashMap<>();
        lineProps.put("rawMedicineName", Map.of("type", "STRING"));
        lineProps.put("genericSaltGuess", Map.of("type", "STRING", "nullable", true));
        lineProps.put("manufacturerGuess", Map.of("type", "STRING", "nullable", true));
        lineProps.put("dosageFormGuess", Map.of("type", "STRING", "nullable", true));
        lineProps.put("batchNumber", Map.of("type", "STRING", "nullable", true));
        lineProps.put("expiryDate", Map.of("type", "STRING", "nullable", true));
        lineProps.put("packQuantity", Map.of("type", "INTEGER"));
        lineProps.put("freePackQuantity", Map.of("type", "INTEGER"));
        lineProps.put("unitsPerPack", Map.of("type", "INTEGER"));
        lineProps.put("mrpPerPack", Map.of("type", "NUMBER", "nullable", true));
        lineProps.put("purchaseRatePerPack", Map.of("type", "NUMBER", "nullable", true));
        lineProps.put("discountPercent", Map.of("type", "NUMBER", "nullable", true));
        lineProps.put("taxRatePercent", Map.of("type", "NUMBER", "nullable", true));
        lineProps.put("printedLineTotal", Map.of("type", "NUMBER", "nullable", true));

        Map<String, Object> itemSchema = new LinkedHashMap<>();
        itemSchema.put("type", "OBJECT");
        itemSchema.put("properties", lineProps);
        itemSchema.put("required", List.of("rawMedicineName", "packQuantity"));

        Map<String, Object> rootProps = new LinkedHashMap<>();
        rootProps.put("supplierName", Map.of("type", "STRING", "nullable", true));
        rootProps.put("supplierInvoiceNumber", Map.of("type", "STRING", "nullable", true));
        rootProps.put("invoiceDate", Map.of("type", "STRING", "nullable", true));
        rootProps.put("printedGrandTotal", Map.of("type", "NUMBER", "nullable", true));
        rootProps.put("lineItems", Map.of("type", "ARRAY", "items", itemSchema));

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "OBJECT");
        schema.put("properties", rootProps);
        schema.put("required", List.of("lineItems"));
        return schema;
    }

    private static String optString(@Nullable JsonNode n, String fallback) {
        String s = nullableString(n);
        return s != null ? s : fallback;
    }

    private static @Nullable String nullableString(@Nullable JsonNode n) {
        if (n == null || n.isNull() || n.isMissingNode()) return null;
        String val = n.asString("").trim();
        return val.isEmpty() || "null".equalsIgnoreCase(val) ? null : val;
    }

    private static int optInt(@Nullable JsonNode n, int fallback) {
        if (n == null || n.isNull() || n.isMissingNode()) return fallback;
        if (n.isNumber()) return n.asInt();
        try {
            return (int) Math.round(Double.parseDouble(n.asString().replaceAll("[^0-9.-]", "")));
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static @Nullable BigDecimal nullableDecimal(@Nullable JsonNode n) {
        if (n == null || n.isNull() || n.isMissingNode()) return null;
        if (n.isNumber()) return n.decimalValue().setScale(2, RoundingMode.HALF_UP);
        try {
            String cleaned = n.asString("").replaceAll("[^0-9.-]", "");
            return cleaned.isEmpty() ? null : new BigDecimal(cleaned).setScale(2, RoundingMode.HALF_UP);
        } catch (Exception ex) {
            return null;
        }
    }
}
