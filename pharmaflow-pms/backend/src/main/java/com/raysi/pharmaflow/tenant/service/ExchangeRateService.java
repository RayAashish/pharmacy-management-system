package com.raysi.pharmaflow.tenant.service;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

@Service
public class ExchangeRateService {

    private static final BigDecimal OFFICIAL_INR_TO_NPR = new BigDecimal("1.6000");

    private final TenantService tenantService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    public ExchangeRateService(TenantService tenantService, ObjectMapper objectMapper) {
        this.tenantService = tenantService;
        this.objectMapper = objectMapper;
    }

    public TenantDtos.LiveFxRateResponse fetchLiveRate(String fromRaw, String toRaw) {
        String from = fromRaw != null && !fromRaw.isBlank() ? fromRaw.trim().toUpperCase(Locale.ROOT) : "INR";
        String to = toRaw != null && !toRaw.isBlank() ? toRaw.trim().toUpperCase(Locale.ROOT) : "NPR";
        TenantDtos.StoreSettingsDto settings = tenantService.getStoreSettings();
        BigDecimal official = settings.officialPeggedRate() != null && settings.officialPeggedRate().compareTo(BigDecimal.ZERO) > 0
                ? settings.officialPeggedRate()
                : OFFICIAL_INR_TO_NPR;
        BigDecimal custom = settings.customFxRate() != null && settings.customFxRate().compareTo(BigDecimal.ZERO) > 0
                ? settings.customFxRate()
                : official;

        if ("INR".equals(from) && "NPR".equals(to)) {
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create("https://open.er-api.com/v6/latest/INR"))
                        .timeout(Duration.ofSeconds(3))
                        .GET()
                        .build();
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) {
                    JsonNode root = objectMapper.readTree(response.body());
                    JsonNode nprNode = root.path("rates").path("NPR");
                    if (nprNode.isNumber()) {
                        BigDecimal live = nprNode.decimalValue().setScale(4, RoundingMode.HALF_UP);
                        if (live.compareTo(BigDecimal.ZERO) > 0) {
                            return new TenantDtos.LiveFxRateResponse(
                                    from,
                                    to,
                                    live,
                                    official,
                                    custom,
                                    settings.fxRateMode(),
                                    true,
                                    Instant.now(),
                                    "Live market FX reference fetched (NRB official peg remains 1 INR = 1.6000 NPR)."
                            );
                        }
                    }
                }
            } catch (Exception ignored) {
                // Graceful offline fallback — never fail billing when offline
            }
        }

        BigDecimal fallback = "CUSTOM".equalsIgnoreCase(settings.fxRateMode()) ? custom : official;
        return new TenantDtos.LiveFxRateResponse(
                from,
                to,
                fallback,
                official,
                custom,
                settings.fxRateMode(),
                false,
                Instant.now(),
                "Offline / pegged fallback active (1 INR = " + fallback + " NPR)."
        );
    }
}
