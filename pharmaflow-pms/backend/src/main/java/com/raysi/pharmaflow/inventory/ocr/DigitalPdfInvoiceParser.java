package com.raysi.pharmaflow.inventory.ocr;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DigitalPdfInvoiceParser {

    private static final Pattern SUPPLIER_LINE = Pattern.compile(
            "(?im)^(?:supplier|vendor|distributor|from|billed\\s*by)\\s*[:\\-]\\s*(.+)$"
    );
    private static final Pattern INVOICE_NO_LINE = Pattern.compile(
            "(?im)(?:invoice\\s*(?:no\\.?|number|#)|bill\\s*(?:no\\.?|#))\\s*[:\\-]\\s*([A-Z0-9][A-Z0-9\\-_/]{2,39})"
    );
    private static final Pattern INVOICE_DATE_LINE = Pattern.compile(
            "(?im)(?:invoice\\s*date|bill\\s*date|date)\\s*[:\\-]\\s*([0-9]{4}-[0-9]{2}-[0-9]{2}|[0-9]{2}/[0-9]{2}/[0-9]{4}|[0-9]{2}-[0-9]{2}-[0-9]{4})"
    );
    private static final Pattern GRAND_TOTAL_LINE = Pattern.compile(
            "(?im)(?:grand\\s*total|net\\s*payable|net\\s*amount|invoice\\s*total)\\s*[:\\-]\\s*(?:rs\\.?|inr|npr|\\$)?\\s*([0-9,]+(?:\\.[0-9]{1,2})?)"
    );
    private static final Pattern PIPE_ROW = Pattern.compile(
            "^\\s*(?:\\d+[.)]?\\s+)?(.+?)\\s*\\|\\s*([A-Z0-9\\-_/]{2,32})\\s*\\|\\s*([0-9A-Za-z/\\-]{4,12})\\s*\\|\\s*(\\d+)\\s*(?:\\|\\s*(\\d+))?\\s*(?:\\|\\s*(\\d+))?\\s*\\|\\s*([0-9]+(?:\\.[0-9]{1,2})?)\\s*\\|\\s*([0-9]+(?:\\.[0-9]{1,2})?)\\s*(?:\\|\\s*([0-9]+(?:\\.[0-9]{1,2})?))?\\s*(?:\\|\\s*([0-9]+(?:\\.[0-9]{1,2})?))?\\s*$"
    );
    private static final Pattern COLUMN_ROW = Pattern.compile(
            "^\\s*(?:\\d+[.)]?\\s+)?([A-Za-z][A-Za-z0-9\\s.+\\-/()]{2,60}?)\\s{2,}([A-Z0-9][A-Z0-9\\-_/]{1,28})\\s+(\\d{4}-\\d{2}-\\d{2}|\\d{2}/\\d{2,4})\\s+(\\d+)(?:\\s+(\\d+))?(?:\\s+(\\d+))?\\s+([0-9]+(?:\\.[0-9]{1,2})?)\\s+([0-9]+(?:\\.[0-9]{1,2})?)(?:\\s+([0-9]+(?:\\.[0-9]{1,2})?))?(?:\\s+([0-9]+(?:\\.[0-9]{1,2})?))?\\s*$"
    );
    private static final Pattern WHOLESALE_PACK_ROW = Pattern.compile(
            "^\\s*(?:\\d+[.)]?\\s+)?(.*?)\\s*\\b([A-Z0-9]{3,}[A-Z0-9\\-_/]{1,24})\\s+(\\d{2}/\\d{4}|\\d{2}/\\d{2}|\\d{4}-\\d{2}-\\d{2})\\s+(\\d+)[xX×](\\d+)\\s+(\\d+)\\s+(\\d+)\\s+([0-9,]+(?:\\.[0-9]{1,2})?)\\s+([0-9,]+(?:\\.[0-9]{1,2})?)\\s+([0-9]+(?:\\.[0-9]{1,2})?)\\s+([0-9]+(?:\\.[0-9]{1,2})?)\\s+([0-9,]+(?:\\.[0-9]{1,2})?)\\s*$"
    );
    private static final Pattern SERIAL_PREFIX = Pattern.compile("^\\d{1,3}[.)]?$");
    private static final Pattern PACK_SPEC = Pattern.compile("(\\d+)\\s*[xX×]\\s*(\\d+)");
    private static final Pattern EXPIRY_PATTERN = Pattern.compile("^(?:\\d{4}-\\d{2}-\\d{2}|\\d{2}/\\d{2,4}|\\d{2}-\\d{2,4}|[A-Za-z]{3}[-/]\\d{2,4})$");
    private static final Set<String> SINGLE_DOSAGE_TAIL_WORDS = Set.of(
            "tablet", "tablets", "tab", "capsule", "capsules", "cap", "syrup", "syp",
            "injection", "inj", "suspension", "susp", "cream", "ointment", "gel", "drops",
            "100ml", "200ml", "60ml", "50ml", "30ml", "10ml", "15ml", "500mg", "650mg", "250mg"
    );

    private DigitalPdfInvoiceParser() {}

    /**
     * Coordinate-aware PDFBox extractor that uses visual X/Y bounding boxes so multi-line
     * cells (Brand Name line 1, Salt + Manufacturer line 2/3) stay cleanly grouped together.
     */
    public static InvoiceOcrDtos.GeminiExtractedInvoice parseDocument(PDDocument doc, String fallbackText) {
        try {
            CoordinateCollector collector = new CoordinateCollector();
            collector.setSortByPosition(true);
            collector.writeText(doc, new StringWriter());
            List<InvoiceOcrDtos.GeminiExtractedLine> coordLines = collector.extractTableLines();
            if (!coordLines.isEmpty()) {
                InvoiceOcrDtos.GeminiExtractedInvoice headerMeta = parseHeaderMetadata(fallbackText);
                return new InvoiceOcrDtos.GeminiExtractedInvoice(
                        headerMeta.supplierName(),
                        headerMeta.supplierInvoiceNumber(),
                        headerMeta.invoiceDate(),
                        headerMeta.printedGrandTotal(),
                        coordLines
                );
            }
        } catch (Exception ignored) {
            // Fall through to text-line parser cleanly if PDF streams omit glyph coordinates.
        }
        return parse(fallbackText);
    }

    public static InvoiceOcrDtos.GeminiExtractedInvoice parse(String rawText) {
        String text = rawText == null ? "" : rawText;
        InvoiceOcrDtos.GeminiExtractedInvoice headerMeta = parseHeaderMetadata(text);

        List<InvoiceOcrDtos.GeminiExtractedLine> rows = new ArrayList<>();
        String[] rawLines = text.split("\\r?\\n");
        for (int i = 0; i < rawLines.length; i++) {
            String line = rawLines[i].trim();
            if (line.isEmpty() || (line.toLowerCase(Locale.ROOT).contains("medicine") && line.toLowerCase(Locale.ROOT).contains("batch"))) {
                continue;
            }
            Matcher m = PIPE_ROW.matcher(line);
            if (!m.matches()) {
                m = COLUMN_ROW.matcher(line);
            }
            if (m.matches()) {
                String name = m.group(1).trim();
                rows.add(new InvoiceOcrDtos.GeminiExtractedLine(
                        name,
                        null,
                        inferDosageForm(name),
                        m.group(2).trim(),
                        m.group(3).trim(),
                        parseInt(m.group(4), 1),
                        parseInt(m.group(5), 0),
                        Math.max(1, parseInt(m.group(6), 10)),
                        parseBigDecimal(m.group(8)),
                        parseBigDecimal(m.group(7)),
                        BigDecimal.ZERO,
                        parseBigDecimal(m.group(9)),
                        parseBigDecimal(m.group(10))
                ));
                continue;
            }

            Matcher wm = WHOLESALE_PACK_ROW.matcher(line);
            if (wm.matches()) {
                String namePart = wm.group(1) != null ? wm.group(1).trim() : "";
                if (namePart.isEmpty() && i > 0) {
                    // Walk upwards carefully past serial numbers / manufacturer tails to grab Line 1 brand
                    int k = i - 1;
                    List<String> blockLines = new ArrayList<>();
                    while (k >= 0 && blockLines.size() < 4) {
                        String prev = rawLines[k].trim();
                        if (prev.isEmpty() || WHOLESALE_PACK_ROW.matcher(prev).matches()
                                || prev.toLowerCase(Locale.ROOT).contains("batch no")) {
                            break;
                        }
                        blockLines.add(0, prev);
                        k--;
                    }
                    if (!blockLines.isEmpty()) {
                        namePart = blockLines.getFirst().replaceFirst("^\\d+[.)]?\\s+", "").trim();
                    }
                }
                if (namePart.length() < 2) {
                    continue;
                }
                int packOuter = Math.max(1, parseInt(wm.group(4), 1));
                int packInner = Math.max(1, parseInt(wm.group(5), 10));
                int unitsPerPack = packOuter * packInner;
                rows.add(new InvoiceOcrDtos.GeminiExtractedLine(
                        namePart,
                        null,
                        inferDosageForm(namePart),
                        wm.group(2).trim(),
                        wm.group(3).trim(),
                        parseInt(wm.group(6), 1),
                        parseInt(wm.group(7), 0),
                        unitsPerPack,
                        parseBigDecimal(wm.group(8)),
                        parseBigDecimal(wm.group(9)),
                        parseBigDecimal(wm.group(10)),
                        parseBigDecimal(wm.group(11)),
                        parseBigDecimal(wm.group(12))
                ));
            }
        }

        return new InvoiceOcrDtos.GeminiExtractedInvoice(
                headerMeta.supplierName(),
                headerMeta.supplierInvoiceNumber(),
                headerMeta.invoiceDate(),
                headerMeta.printedGrandTotal(),
                rows
        );
    }

    private static InvoiceOcrDtos.GeminiExtractedInvoice parseHeaderMetadata(String text) {
        String supplierName = extractGroup(SUPPLIER_LINE, text);
        if (supplierName == null) {
            supplierName = inferHeaderSupplier(text);
        }
        String invoiceNo = extractGroup(INVOICE_NO_LINE, text);
        String invoiceDate = extractGroup(INVOICE_DATE_LINE, text);
        BigDecimal printedTotal = parseBigDecimal(extractGroup(GRAND_TOTAL_LINE, text));
        return new InvoiceOcrDtos.GeminiExtractedInvoice(supplierName, invoiceNo, invoiceDate, printedTotal, List.of());
    }

    public static @Nullable LocalDate parseFlexibleDate(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        for (String pattern : List.of("yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy", "MM/dd/yyyy")) {
            try {
                return LocalDate.parse(trimmed, DateTimeFormatter.ofPattern(pattern));
            } catch (Exception ignored) {
            }
        }
        for (String ymPattern : List.of("MM/yy", "MM/yyyy", "MM-yy", "MM-yyyy", "MMM-yyyy", "MMM/yyyy")) {
            try {
                DateTimeFormatter fmt = new DateTimeFormatterBuilder()
                        .parseCaseInsensitive()
                        .appendPattern(ymPattern)
                        .toFormatter(Locale.ENGLISH);
                return YearMonth.parse(trimmed, fmt).atEndOfMonth();
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static @Nullable String extractGroup(Pattern p, String text) {
        Matcher m = p.matcher(text);
        if (m.find()) {
            String val = m.group(1).trim();
            return val.isEmpty() ? null : val;
        }
        return null;
    }

    private static @Nullable String inferHeaderSupplier(String text) {
        for (String line : text.split("\\r?\\n")) {
            String clean = line.trim();
            if (clean.length() >= 4
                    && !clean.toLowerCase(Locale.ROOT).contains("tax invoice")
                    && !clean.toLowerCase(Locale.ROOT).contains("tax / purchase invoice")
                    && !clean.toLowerCase(Locale.ROOT).contains("wholesale invoice")
                    && !clean.toLowerCase(Locale.ROOT).contains("invoice no")) {
                return clean.length() > 120 ? clean.substring(0, 120) : clean;
            }
        }
        return null;
    }

    private static String inferDosageForm(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.contains("syrup") || lower.contains("susp") || lower.contains("ml")) return "SYRUP";
        if (lower.contains("inj") || lower.contains("vial")) return "INJECTION";
        if (lower.contains("cap")) return "CAPSULE";
        if (lower.contains("tape") || lower.contains("gauze") || lower.contains("syringe") || lower.contains("bandage")) return "SURGICAL";
        return "TABLET";
    }

    private static int parseInt(@Nullable String s, int fallback) {
        if (s == null || s.isBlank()) return fallback;
        try {
            return Integer.parseInt(s.replaceAll("[^0-9-]", "").trim());
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static @Nullable BigDecimal parseBigDecimal(@Nullable String s) {
        if (s == null || s.isBlank()) return null;
        try {
            String stripped = s.replace(",", "").trim();
            Matcher m = Pattern.compile("(-?\\d+(?:\\.\\d+)?)").matcher(stripped);
            return m.find() ? new BigDecimal(m.group(1)).setScale(2, RoundingMode.HALF_UP) : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private enum ColType {
        INDEX, ITEM, BATCH, EXPIRY, PACK, QTY, FREE, MRP, RATE, DISC, TAX, TOTAL
    }

    private record WordSpan(int page, float xStart, float xEnd, float y, String text) {
        float xCenter() {
            return (xStart + xEnd) * 0.5f;
        }
    }

    private record ColumnDef(ColType type, float xCenter, float minX, float maxX) {}

    private static final class ItemBlock {
        final List<String> itemSubLines = new ArrayList<>();
        String batch = "";
        String expiry = "";
        String pack = "";
        String qty = "";
        String free = "";
        String mrp = "";
        String rate = "";
        String disc = "";
        String tax = "";
        String total = "";

        boolean hasPricingOrBatch() {
            return !batch.isEmpty() || !expiry.isEmpty() || !rate.isEmpty() || !mrp.isEmpty() || !qty.isEmpty();
        }
    }

    private static final class CoordinateCollector extends PDFTextStripper {
        private final List<WordSpan> spans = new ArrayList<>();

        CoordinateCollector() throws IOException {
            super();
        }

        @Override
        protected void writeString(String text, List<TextPosition> textPositions) throws IOException {
            if (textPositions == null || textPositions.isEmpty()) {
                return;
            }
            int page = getCurrentPageNo();
            StringBuilder buf = new StringBuilder();
            float segStart = 0f;
            float segEnd = 0f;
            float segY = 0f;
            TextPosition prevPos = null;

            for (TextPosition tp : textPositions) {
                String unicode = tp.getUnicode();
                if (unicode == null) continue;
                boolean isSpace = unicode.trim().isEmpty();
                float curX = tp.getXDirAdj();
                float curW = Math.max(0.5f, tp.getWidthDirAdj());
                float gap = prevPos != null ? curX - (prevPos.getXDirAdj() + prevPos.getWidthDirAdj()) : 0f;
                float gapThreshold = Math.max(2.0f, tp.getWidthOfSpace() * 0.65f);

                if (isSpace || (prevPos != null && (!buf.isEmpty()) && gap > gapThreshold)) {
                    if (!buf.isEmpty()) {
                        spans.add(new WordSpan(page, segStart, segEnd, segY, buf.toString()));
                        buf.setLength(0);
                    }
                    if (isSpace) {
                        prevPos = tp;
                        continue;
                    }
                }
                if (buf.isEmpty()) {
                    segStart = curX;
                    segY = tp.getYDirAdj();
                }
                buf.append(unicode);
                segEnd = curX + curW;
                prevPos = tp;
            }
            if (!buf.isEmpty()) {
                spans.add(new WordSpan(page, segStart, segEnd, segY, buf.toString()));
            }
        }

        List<InvoiceOcrDtos.GeminiExtractedLine> extractTableLines() {
            Map<Integer, List<WordSpan>> byPage = new LinkedHashMap<>();
            for (WordSpan s : spans) {
                byPage.computeIfAbsent(s.page(), k -> new ArrayList<>()).add(s);
            }

            List<ItemBlock> allBlocks = new ArrayList<>();
            for (List<WordSpan> pageSpans : byPage.values()) {
                pageSpans.sort(Comparator.comparingDouble(WordSpan::y).thenComparingDouble(WordSpan::xStart));
                List<List<WordSpan>> visualRows = groupVisualRows(pageSpans);

                int headerIdx = -1;
                List<ColumnDef> columns = List.of();
                for (int r = 0; r < visualRows.size(); r++) {
                    List<ColumnDef> candidateCols = detectColumns(visualRows.get(r));
                    if (candidateCols.size() >= 4
                            && candidateCols.stream().anyMatch(c -> c.type() == ColType.ITEM)
                            && candidateCols.stream().anyMatch(c -> c.type() == ColType.BATCH || c.type() == ColType.RATE || c.type() == ColType.MRP)) {
                        headerIdx = r;
                        columns = candidateCols;
                        break;
                    }
                }
                if (headerIdx < 0) {
                    continue;
                }

                ItemBlock current = null;
                for (int r = headerIdx + 1; r < visualRows.size(); r++) {
                    List<WordSpan> row = visualRows.get(r);
                    String joinedFull = joinSpans(row).toLowerCase(Locale.ROOT);
                    if (joinedFull.contains("sub total") || joinedFull.contains("subtotal")
                            || joinedFull.contains("grand total") || joinedFull.contains("net payable")
                            || joinedFull.contains("authorised signatory") || joinedFull.contains("amount in words")) {
                        break;
                    }

                    Map<ColType, String> cells = mapRowToColumns(row, columns);
                    String itemText = cells.getOrDefault(ColType.ITEM, "").trim();
                    String indexText = cells.getOrDefault(ColType.INDEX, "").trim();
                    String batchText = cells.getOrDefault(ColType.BATCH, "").trim();
                    String expiryText = cells.getOrDefault(ColType.EXPIRY, "").trim();
                    String packText = cells.getOrDefault(ColType.PACK, "").trim();
                    String qtyText = cells.getOrDefault(ColType.QTY, "").trim();
                    String freeText = cells.getOrDefault(ColType.FREE, "").trim();
                    String mrpText = cells.getOrDefault(ColType.MRP, "").trim();
                    String rateText = cells.getOrDefault(ColType.RATE, "").trim();
                    String discText = cells.getOrDefault(ColType.DISC, "").trim();
                    String taxText = cells.getOrDefault(ColType.TAX, "").trim();
                    String totalText = cells.getOrDefault(ColType.TOTAL, "").trim();

                    // Handle edge case when '#' column spilled into left side of ITEM text cleanly
                    if (indexText.isEmpty() && !itemText.isEmpty()) {
                        String[] parts = itemText.split("\\s+", 2);
                        if (parts.length == 2 && SERIAL_PREFIX.matcher(parts[0]).matches() && (!batchText.isEmpty() || !rateText.isEmpty())) {
                            indexText = parts[0];
                            itemText = parts[1].trim();
                        }
                    }

                    boolean startsWithSerial = SERIAL_PREFIX.matcher(indexText).matches();
                    boolean hasBodyMetrics = !batchText.isEmpty() || EXPIRY_PATTERN.matcher(expiryText).matches()
                            || (!qtyText.isEmpty() && parseBigDecimal(qtyText) != null)
                            || (!rateText.isEmpty() && parseBigDecimal(rateText) != null)
                            || (!mrpText.isEmpty() && parseBigDecimal(mrpText) != null);

                    if (startsWithSerial || (hasBodyMetrics && (current == null || current.hasPricingOrBatch()))) {
                        if (current != null && !current.itemSubLines.isEmpty() && current.hasPricingOrBatch()) {
                            allBlocks.add(current);
                        }
                        current = new ItemBlock();
                        if (!itemText.isEmpty()) current.itemSubLines.add(itemText);
                        current.batch = batchText;
                        current.expiry = expiryText;
                        current.pack = packText;
                        current.qty = qtyText;
                        current.free = freeText;
                        current.mrp = mrpText;
                        current.rate = rateText;
                        current.disc = discText;
                        current.tax = taxText;
                        current.total = totalText;
                    } else if (current != null) {
                        if (hasBodyMetrics && !current.hasPricingOrBatch()) {
                            current.batch = batchText;
                            current.expiry = expiryText;
                            current.pack = packText;
                            current.qty = qtyText;
                            current.free = freeText;
                            current.mrp = mrpText;
                            current.rate = rateText;
                            current.disc = discText;
                            current.tax = taxText;
                            current.total = totalText;
                        }
                        if (!itemText.isEmpty()) {
                            current.itemSubLines.add(itemText);
                        }
                    }
                }
                if (current != null && !current.itemSubLines.isEmpty() && current.hasPricingOrBatch()) {
                    allBlocks.add(current);
                }
            }

            List<InvoiceOcrDtos.GeminiExtractedLine> results = new ArrayList<>(allBlocks.size());
            for (ItemBlock block : allBlocks) {
                results.add(toExtractedLine(block));
            }
            return results;
        }

        private static InvoiceOcrDtos.GeminiExtractedLine toExtractedLine(ItemBlock block) {
            List<String> lines = block.itemSubLines;
            StringBuilder brandBuilder = new StringBuilder(lines.getFirst().trim());
            int saltStartIdx = 1;
            if (lines.size() > 1) {
                String second = lines.get(1).trim();
                String lowerSecond = second.toLowerCase(Locale.ROOT);
                // Merge wrapped dosage word like "Tablet" or "100ml" belonging to Line 1 Brand Name
                if (!second.contains("·") && !second.contains("+")
                        && SINGLE_DOSAGE_TAIL_WORDS.contains(lowerSecond)) {
                    brandBuilder.append(' ').append(second);
                    saltStartIdx = 2;
                }
            }
            String brandName = brandBuilder.toString().replaceAll("\\s+", " ").trim();

            StringBuilder saltBuf = new StringBuilder();
            String manufacturer = null;
            for (int i = saltStartIdx; i < lines.size(); i++) {
                String sub = lines.get(i).trim();
                if (sub.contains("·") || sub.contains("•")) {
                    String[] parts = sub.split("[·•]");
                    for (int p = 0; p < parts.length; p++) {
                        String seg = parts[p].trim();
                        if (seg.isEmpty()) continue;
                        if (p == parts.length - 1 && !looksLikeSalt(seg)) {
                            manufacturer = manufacturer == null ? seg : manufacturer + " " + seg;
                        } else {
                            if (!saltBuf.isEmpty()) saltBuf.append(' ');
                            saltBuf.append(seg);
                        }
                    }
                } else if (looksLikeSalt(sub)) {
                    if (!saltBuf.isEmpty()) saltBuf.append(' ');
                    saltBuf.append(sub);
                } else {
                    String prevEnding = saltBuf.toString().trim();
                    if (!prevEnding.isEmpty() && (prevEnding.endsWith("+") || prevEnding.endsWith("·"))) {
                        saltBuf.append(' ').append(sub);
                    } else {
                        manufacturer = manufacturer == null ? sub : manufacturer + " " + sub;
                    }
                }
            }

            String saltStr = saltBuf.toString().replaceAll("\\s*·\\s*$", "").replaceAll("\\s+", " ").trim();
            int unitsPerPack = 10;
            Matcher pm = PACK_SPEC.matcher(block.pack);
            if (pm.find()) {
                unitsPerPack = Math.max(1, parseInt(pm.group(1), 1) * parseInt(pm.group(2), 10));
            } else if (!block.pack.isBlank()) {
                unitsPerPack = Math.max(1, parseInt(block.pack, 10));
            }

            BigDecimal mrp = parseBigDecimal(block.mrp);
            BigDecimal rate = parseBigDecimal(block.rate);
            BigDecimal disc = parseBigDecimal(block.disc);
            BigDecimal tax = parseBigDecimal(block.tax);
            BigDecimal total = parseBigDecimal(block.total);

            return new InvoiceOcrDtos.GeminiExtractedLine(
                    brandName,
                    saltStr.isEmpty() ? null : saltStr,
                    inferDosageForm(brandName),
                    block.batch.isEmpty() ? null : block.batch,
                    block.expiry.isEmpty() ? null : block.expiry,
                    Math.max(1, parseInt(block.qty, 1)),
                    Math.max(0, parseInt(block.free, 0)),
                    unitsPerPack,
                    mrp,
                    rate,
                    disc != null ? disc : BigDecimal.ZERO,
                    tax != null ? tax : BigDecimal.ZERO,
                    total,
                    manufacturer
            );
        }

        private static boolean looksLikeSalt(String text) {
            String lower = text.toLowerCase(Locale.ROOT);
            return lower.matches(".*\\b\\d+(?:\\.\\d+)?\\s*(?:mg|mcg|gm|g|ml|iu|%)\\b.*")
                    || lower.contains("+")
                    || lower.contains("acid ")
                    || lower.contains("sodium");
        }

        private static List<List<WordSpan>> groupVisualRows(List<WordSpan> spans) {
            List<List<WordSpan>> rows = new ArrayList<>();
            for (WordSpan s : spans) {
                if (rows.isEmpty()) {
                    List<WordSpan> first = new ArrayList<>();
                    first.add(s);
                    rows.add(first);
                    continue;
                }
                List<WordSpan> lastRow = rows.getLast();
                float avgY = (float) lastRow.stream().mapToDouble(WordSpan::y).average().orElse(s.y());
                if (Math.abs(s.y() - avgY) <= 3.5f) {
                    lastRow.add(s);
                } else {
                    lastRow.sort(Comparator.comparingDouble(WordSpan::xStart));
                    List<WordSpan> next = new ArrayList<>();
                    next.add(s);
                    rows.add(next);
                }
            }
            if (!rows.isEmpty()) {
                rows.getLast().sort(Comparator.comparingDouble(WordSpan::xStart));
            }
            return rows;
        }

        private static List<ColumnDef> detectColumns(List<WordSpan> headerRow) {
            // Merge adjacent words belonging to the same header label without bridging across adjacent columns
            List<WordSpan> mergedHeaders = new ArrayList<>();
            for (WordSpan w : headerRow) {
                if (!mergedHeaders.isEmpty()) {
                    WordSpan prev = mergedHeaders.getLast();
                    float gap = w.xStart() - prev.xEnd();
                    ColType prevCol = classifyHeader(prev.text());
                    ColType curCol = classifyHeader(w.text());
                    boolean competingCol = prevCol != null && curCol != null && prevCol != curCol
                            && !prev.text().trim().equalsIgnoreCase("net");
                    if (gap <= 4.5f && !competingCol) {
                        mergedHeaders.set(mergedHeaders.size() - 1,
                                new WordSpan(prev.page(), prev.xStart(), w.xEnd(), prev.y(), prev.text() + " " + w.text()));
                        continue;
                    }
                }
                mergedHeaders.add(w);
            }

            List<ColumnDef> raw = new ArrayList<>();
            for (WordSpan h : mergedHeaders) {
                ColType type = classifyHeader(h.text());
                if (type != null && raw.stream().noneMatch(c -> c.type() == type)) {
                    raw.add(new ColumnDef(type, h.xCenter(), h.xStart(), h.xEnd()));
                }
            }
            raw.sort(Comparator.comparingDouble(ColumnDef::xCenter));
            if (raw.isEmpty()) return List.of();

            List<ColumnDef> bounded = new ArrayList<>(raw.size());
            for (int i = 0; i < raw.size(); i++) {
                ColumnDef cur = raw.get(i);
                float minX = i == 0 ? Float.NEGATIVE_INFINITY : (raw.get(i - 1).xCenter() + cur.xCenter()) * 0.5f;
                float maxX = i == raw.size() - 1 ? Float.POSITIVE_INFINITY : (cur.xCenter() + raw.get(i + 1).xCenter()) * 0.5f;
                // Give ITEM column slightly wider left edge if INDEX & ITEM sit close
                if (cur.type() == ColType.ITEM && i > 0 && raw.get(i - 1).type() == ColType.INDEX) {
                    minX = Math.max(raw.get(i - 1).maxX() + 2f, raw.get(i - 1).xCenter() + 10f);
                }
                bounded.add(new ColumnDef(cur.type(), cur.xCenter(), minX, maxX));
            }
            // Also widen ITEM maxX slightly towards BATCH start
            for (int i = 0; i < bounded.size() - 1; i++) {
                if (bounded.get(i).type() == ColType.INDEX && bounded.get(i + 1).type() == ColType.ITEM) {
                    float split = bounded.get(i + 1).minX();
                    ColumnDef idx = bounded.get(i);
                    bounded.set(i, new ColumnDef(idx.type(), idx.xCenter(), idx.minX(), split));
                }
            }
            return bounded;
        }

        private static @Nullable ColType classifyHeader(String label) {
            String l = label.toLowerCase(Locale.ROOT).trim();
            if ("#".equals(l) || "sr".equals(l) || "s.no".equals(l) || "sno".equals(l) || l.startsWith("# ")) return ColType.INDEX;
            if (l.contains("item") || l.contains("medicine") || l.contains("product") || l.contains("particular")) return ColType.ITEM;
            if (l.contains("batch")) return ColType.BATCH;
            if (l.contains("exp")) return ColType.EXPIRY;
            if (l.contains("pack")) return ColType.PACK;
            if (l.contains("free")) return ColType.FREE;
            if (l.contains("qty") || l.contains("quantity")) return ColType.QTY;
            if (l.contains("mrp")) return ColType.MRP;
            if (l.contains("rate") || l.contains("price") || l.contains("ptr")) return ColType.RATE;
            if (l.contains("disc")) return ColType.DISC;
            if (l.contains("vat") || l.contains("gst") || l.contains("tax")) return ColType.TAX;
            if (l.contains("net") || l.contains("amt") || l.contains("amount") || l.contains("total")) return ColType.TOTAL;
            return null;
        }

        private static Map<ColType, String> mapRowToColumns(List<WordSpan> row, List<ColumnDef> cols) {
            Map<ColType, StringBuilder> builders = new LinkedHashMap<>();
            for (WordSpan w : row) {
                float cx = w.xCenter();
                ColumnDef matched = cols.getFirst();
                for (ColumnDef c : cols) {
                    if (cx >= c.minX() && cx < c.maxX()) {
                        matched = c;
                        break;
                    }
                }
                StringBuilder sb = builders.computeIfAbsent(matched.type(), k -> new StringBuilder());
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(w.text());
            }
            Map<ColType, String> result = new LinkedHashMap<>();
            builders.forEach((k, v) -> result.put(k, v.toString().trim()));
            return result;
        }

        private static String joinSpans(List<WordSpan> spans) {
            StringBuilder sb = new StringBuilder();
            for (WordSpan s : spans) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(s.text());
            }
            return sb.toString();
        }
    }
}
