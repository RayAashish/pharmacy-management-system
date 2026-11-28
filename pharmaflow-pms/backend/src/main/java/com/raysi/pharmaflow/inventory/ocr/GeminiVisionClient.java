package com.raysi.pharmaflow.inventory.ocr;

import org.jspecify.annotations.Nullable;

import java.util.List;

public interface GeminiVisionClient {

    InvoiceOcrDtos.GeminiExtractedInvoice extractFromImages(
            String apiKey,
            String model,
            List<byte[]> imageBytesList,
            String mimeType,
            @Nullable String digitalHintText
    );

    InvoiceOcrDtos.GeminiExtractedInvoice extractFromDigitalText(
            String apiKey,
            String model,
            String extractedPdfText
    );

    InvoiceOcrDtos.AiScannerTestResponse testKey(String apiKey, String model, String source);
}
