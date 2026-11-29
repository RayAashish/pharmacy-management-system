package com.raysi.pharmaflow.inventory.ocr;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    // Matches delimited or multi-space columns:
    // Name | Batch | Expiry | Packs | Free | Units/Pack | Rate | MRP | Tax% | Total
    private static final Pattern PIPE_ROW = Pattern.compile(
            "^\\s*(?:\\d+[.)]?\\s+)?(.+?)\\s*\\|\\s*([A-Z0-9\\-_/]{2,32})\\s*\\|\\s*([0-9A-Za-z/\\-]{4,12})\\s*\\|\\s*(\\d+)\\s*(?:\\|\\s*(\\d+))?\\s*(?:\\|\\s*(\\d+))?\\s*\\|\\s*([0-9]+(?:\\.[0-9]{1,2})?)\\s*\\|\\s*([0-9]+(?:\\.[0-9]{1,2})?)\\s*(?:\\|\\s*([0-9]+(?:\\.[0-9]{1,2})?))?\\s*(?:\\|\\s*([0-9]+(?:\\.[0-9]{1,2})?))?\\s*$"
    );
    // Matches whitespace-column rows like:
    // Dolo 650   DL-892   2028-04-30   10   2   15   28.50   36.00   13   322.05
    private static final Pattern COLUMN_ROW = Pattern.compile(
            "^\\s*(?:\\d+[.)]?\\s+)?([A-Za-z][A-Za-z0-9\\s.+\\-/()]{2,60}?)\\s{2,}([A-Z0-9][A-Z0-9\\-_/]{1,28})\\s+(\\d{4}-\\d{2}-\\d{2}|\\d{2}/\\d{2,4})\\s+(\\d+)(?:\\s+(\\d+))?(?:\\s+(\\d+))?\\s+([0-9]+(?:\\.[0-9]{1,2})?)\\s+([0-9]+(?:\\.[0-9]{1,2})?)(?:\\s+([0-9]+(?:\\.[0-9]{1,2})?))?(?:\\s+([0-9]+(?:\\.[0-9]{1,2})?))?\\s*$"
    );
    // Matches standard distributor tax invoice rows using 1x10 / 1x15 pack specs & MRP-first pricing:
    // 1 Augmentin 625 Duo Tablet AUG2619A 09/2028 1x10 20 2 210.00 168.00 5.0 0 3,192.00
    private static final Pattern WHOLESALE_PACK_ROW = Pattern.compile(
            "^\\s*(?:\\d+[.)]?\\s+)?(.*?)\\s*\\b([A-Z0-9]{3,}[A-Z0-9\\-_/]{1,24})\\s+(\\d{2}/\\d{4}|\\d{2}/\\d{2}|\\d{4}-\\d{2}-\\d{2})\\s+(\\d+)[xX×](\\d+)\\s+(\\d+)\\s+(\\d+)\\s+([0-9,]+(?:\\.[0-9]{1,2})?)\\s+([0-9,]+(?:\\.[0-9]{1,2})?)\\s+([0-9]+(?:\\.[0-9]{1,2})?)\\s+([0-9]+(?:\\.[0-9]{1,2})?)\\s+([0-9,]+(?:\\.[0-9]{1,2})?)\\s*$"
    );

    private DigitalPdfInvoiceParser() {}

    public static InvoiceOcrDtos.GeminiExtractedInvoice parse(String rawText) {
        String text = rawText == null ? "" : rawText;
        String supplierName = extractGroup(SUPPLIER_LINE, text);
        if (supplierName == null) {
            supplierName = inferHeaderSupplier(text);
        }
        String invoiceNo = extractGroup(INVOICE_NO_LINE, text);
        String invoiceDate = extractGroup(INVOICE_DATE_LINE, text);
        BigDecimal printedTotal = parseBigDecimal(extractGroup(GRAND_TOTAL_LINE, text));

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
                String batch = m.group(2).trim();
                String exp = m.group(3).trim();
                int packs = parseInt(m.group(4), 1);
                int free = parseInt(m.group(5), 0);
                int unitsPerPack = Math.max(1, parseInt(m.group(6), 10));
                BigDecimal rate = parseBigDecimal(m.group(7));
                BigDecimal mrp = parseBigDecimal(m.group(8));
                BigDecimal tax = parseBigDecimal(m.group(9));
                BigDecimal lineTotal = parseBigDecimal(m.group(10));
                rows.add(new InvoiceOcrDtos.GeminiExtractedLine(
                        name,
                        null,
                        inferDosageForm(name),
                        batch,
                        exp,
                        packs,
                        free,
                        unitsPerPack,
                        mrp,
                        rate,
                        BigDecimal.ZERO,
                        tax,
                        lineTotal
                ));
                continue;
            }

            Matcher wm = WHOLESALE_PACK_ROW.matcher(line);
            if (wm.matches()) {
                String namePart = wm.group(1) != null ? wm.group(1).trim() : "";
                if (namePart.isEmpty() && i > 0) {
                    namePart = rawLines[i - 1].trim().replaceFirst("^\\d+[.)]?\\s+", "");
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
                supplierName,
                invoiceNo,
                invoiceDate,
                printedTotal,
                rows
        );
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
                    && !clean.toLowerCase(Locale.ROOT).contains("wholesale invoice")
                    && !clean.toLowerCase(Locale.ROOT).contains("invoice no")) {
                return clean.length() > 120 ? clean.substring(0, 120) : clean;
            }
        }
        return null;
    }

    private static @Nullable String inferDosageForm(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.contains("syrup") || lower.contains("susp") || lower.contains("ml")) return "SYRUP";
        if (lower.contains("inj") || lower.contains("vial")) return "INJECTION";
        if (lower.contains("cap")) return "CAPSULE";
        return "TABLET";
    }

    private static int parseInt(@Nullable String s, int fallback) {
        if (s == null || s.isBlank()) return fallback;
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static @Nullable BigDecimal parseBigDecimal(@Nullable String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return new BigDecimal(s.replace(",", "").trim()).setScale(2, RoundingMode.HALF_UP);
        } catch (Exception ex) {
            return null;
        }
    }
}
