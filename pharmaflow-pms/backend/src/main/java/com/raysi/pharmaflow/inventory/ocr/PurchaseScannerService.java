package com.raysi.pharmaflow.inventory.ocr;

import com.raysi.pharmaflow.backup.service.SnapshotCryptoService;
import com.raysi.pharmaflow.catalog.dto.CatalogDtos;
import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.catalog.model.MedicineItem;
import com.raysi.pharmaflow.catalog.model.UnitType;
import com.raysi.pharmaflow.catalog.repository.MedicineItemRepository;
import com.raysi.pharmaflow.catalog.service.CatalogService;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.event.TenantDataChangedEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.security.AuthenticatedUser;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
import com.raysi.pharmaflow.inventory.model.Supplier;
import com.raysi.pharmaflow.inventory.repository.SupplierRepository;
import com.raysi.pharmaflow.inventory.service.InventoryService;
import com.raysi.pharmaflow.tenant.model.Tenant;
import com.raysi.pharmaflow.tenant.repository.TenantRepository;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class PurchaseScannerService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal MATH_TOLERANCE = new BigDecimal("0.75");
    private static final int MAX_RENDERED_PDF_PAGES = 4;

    private final TenantAiSettingsRepository aiSettingsRepository;
    private final InvoiceScanLogRepository scanLogRepository;
    private final TenantRepository tenantRepository;
    private final MedicineItemRepository medicineRepository;
    private final SupplierRepository supplierRepository;
    private final CatalogService catalogService;
    private final InventoryService inventoryService;
    private final GeminiVisionClient geminiVisionClient;
    private final SnapshotCryptoService cryptoService;
    private final ApplicationEventPublisher eventPublisher;
    private final String envFallbackGeminiKey;
    private final String defaultModel;

    public PurchaseScannerService(
            TenantAiSettingsRepository aiSettingsRepository,
            InvoiceScanLogRepository scanLogRepository,
            TenantRepository tenantRepository,
            MedicineItemRepository medicineRepository,
            SupplierRepository supplierRepository,
            CatalogService catalogService,
            InventoryService inventoryService,
            GeminiVisionClient geminiVisionClient,
            SnapshotCryptoService cryptoService,
            ApplicationEventPublisher eventPublisher,
            @Value("${pharmaflow.ai.gemini-api-key:}") String envFallbackGeminiKey,
            @Value("${pharmaflow.ai.default-model:gemini-3.5-flash}") String defaultModel
    ) {
        this.aiSettingsRepository = aiSettingsRepository;
        this.scanLogRepository = scanLogRepository;
        this.tenantRepository = tenantRepository;
        this.medicineRepository = medicineRepository;
        this.supplierRepository = supplierRepository;
        this.catalogService = catalogService;
        this.inventoryService = inventoryService;
        this.geminiVisionClient = geminiVisionClient;
        this.cryptoService = cryptoService;
        this.eventPublisher = eventPublisher;
        this.envFallbackGeminiKey = envFallbackGeminiKey == null ? "" : envFallbackGeminiKey.trim();
        this.defaultModel = defaultModel;
    }

    @Transactional(readOnly = true)
    public InvoiceOcrDtos.AiScannerSettingsDto getAiSettings() {
        UUID tenantId = SecurityUtils.currentTenantId();
        Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
        boolean platformEnabled = tenant == null || tenant.isAiScannerEnabled();
        TenantAiSettings settings = aiSettingsRepository.findById(tenantId)
                .orElseGet(() -> defaultSettingsEntity(tenantId));
        String customKey = decryptCustomKey(settings);
        boolean hasCustom = customKey != null && !customKey.isBlank();
        return new InvoiceOcrDtos.AiScannerSettingsDto(
                settings.isAiScannerEnabled(),
                hasCustom,
                hasCustom ? maskKey(customKey) : null,
                !hasCustom && !envFallbackGeminiKey.isBlank(),
                settings.getPreferredVisionModel(),
                settings.getMonthlyScanCount(),
                platformEnabled,
                settings.getUpdatedAt()
        );
    }

    @Transactional(readOnly = true)
    public InvoiceOcrDtos.ScannerStatusDto getScannerStatus() {
        UUID tenantId = SecurityUtils.currentTenantId();
        Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
        boolean platformEnabled = tenant == null || tenant.isAiScannerEnabled();
        TenantAiSettings settings = aiSettingsRepository.findById(tenantId)
                .orElseGet(() -> defaultSettingsEntity(tenantId));
        String key = resolveEffectiveKey(settings);
        return new InvoiceOcrDtos.ScannerStatusDto(
                platformEnabled && settings.isAiScannerEnabled(),
                settings.isAiScannerEnabled(),
                platformEnabled,
                key != null && !key.isBlank(),
                settings.getPreferredVisionModel(),
                settings.getMonthlyScanCount()
        );
    }

    @Transactional
    public InvoiceOcrDtos.AiScannerSettingsDto updateAiSettings(InvoiceOcrDtos.UpdateAiScannerSettingsRequest req) {
        UUID tenantId = SecurityUtils.currentTenantId();
        TenantAiSettings settings = aiSettingsRepository.findById(tenantId)
                .orElseGet(() -> defaultSettingsEntity(tenantId));
        settings.setAiScannerEnabled(req.aiScannerEnabled());
        settings.setPreferredVisionModel(req.preferredVisionModel().trim());

        if (Boolean.TRUE.equals(req.clearCustomKey())) {
            settings.setGeminiApiKeyEncrypted(null);
        } else if (req.geminiApiKey() != null && !req.geminiApiKey().isBlank()) {
            settings.setGeminiApiKeyEncrypted(cryptoService.encryptSecret(req.geminiApiKey().trim()));
        }
        settings.setUpdatedAt(Instant.now());
        aiSettingsRepository.saveAndFlush(settings);

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.SETTINGS_UPDATED,
                "TenantAiSettings",
                tenantId.toString(),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Updated AI Invoice Scanner settings (enabled=" + settings.isAiScannerEnabled()
                        + ", model=" + settings.getPreferredVisionModel() + ")",
                null,
                Map.of("aiScannerEnabled", settings.isAiScannerEnabled(), "model", settings.getPreferredVisionModel())
        ));
        return getAiSettings();
    }

    public InvoiceOcrDtos.AiScannerTestResponse testAiSettings(@Nullable String overrideKey) {
        UUID tenantId = SecurityUtils.currentTenantId();
        TenantAiSettings settings = aiSettingsRepository.findById(tenantId)
                .orElseGet(() -> defaultSettingsEntity(tenantId));
        String key;
        String source;
        if (overrideKey != null && !overrideKey.isBlank()) {
            key = overrideKey.trim();
            source = "unsaved input key";
        } else {
            String custom = decryptCustomKey(settings);
            if (custom != null && !custom.isBlank()) {
                key = custom;
                source = "encrypted tenant key";
            } else if (!envFallbackGeminiKey.isBlank()) {
                key = envFallbackGeminiKey;
                source = ".env fallback key";
            } else {
                return new InvoiceOcrDtos.AiScannerTestResponse(
                        false,
                        "none",
                        settings.getPreferredVisionModel(),
                        "No Gemini API key configured yet. Paste your free Google AI Studio key first."
                );
            }
        }
        return geminiVisionClient.testKey(key, settings.getPreferredVisionModel(), source);
    }

    @Transactional(readOnly = true)
    public List<InvoiceOcrDtos.InvoiceScanLogDto> listRecentScans() {
        UUID tenantId = SecurityUtils.currentTenantId();
        return scanLogRepository.findTop20ByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(s -> new InvoiceOcrDtos.InvoiceScanLogDto(
                        s.getId(),
                        s.getFileName(),
                        s.getExtractionEngine(),
                        s.getItemsDetected(),
                        s.getStatus(),
                        s.getCommittedPurchaseId(),
                        s.getUploadedByUsername(),
                        s.getErrorMessage(),
                        s.getCreatedAt()
                ))
                .toList();
    }

    public InvoiceOcrDtos.InvoiceScanResponse scanInvoice(MultipartFile file) {
        UUID tenantId = SecurityUtils.currentTenantId();
        AuthenticatedUser user = SecurityUtils.currentUser();

        Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
        if (tenant != null && !tenant.isAiScannerEnabled()) {
            throw new BusinessRuleException(
                    "AI_SCANNER_DISABLED_BY_PLATFORM",
                    "AI Invoice Scanner is disabled for this pharmacy workspace by the Platform administrator."
            );
        }

        TenantAiSettings settings = aiSettingsRepository.findById(tenantId)
                .orElseGet(() -> defaultSettingsEntity(tenantId));
        if (!settings.isAiScannerEnabled()) {
            throw new BusinessRuleException(
                    "AI_SCANNER_DISABLED",
                    "AI Invoice Scanner is turned off in Store & Backups -> AI Invoice Scanner."
            );
        }

        if (file.isEmpty()) {
            throw new BusinessRuleException("EMPTY_INVOICE_FILE", "Select a PDF or image invoice before scanning.");
        }

        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "invoice-upload";
        String lowerName = fileName.toLowerCase(Locale.ROOT);
        String contentType = file.getContentType() != null ? file.getContentType().toLowerCase(Locale.ROOT) : "";

        boolean isPdf = lowerName.endsWith(".pdf") || contentType.contains("pdf");
        String imageMime = detectImageMime(lowerName, contentType);
        if (!isPdf && imageMime == null) {
            throw new BusinessRuleException(
                    "UNSUPPORTED_INVOICE_FORMAT",
                    "Only PDF, JPG, PNG, and WEBP invoice files are supported."
            );
        }

        byte[] rawBytes;
        try {
            rawBytes = file.getBytes();
        } catch (IOException ex) {
            throw new BusinessRuleException("FILE_READ_ERROR", "Unable to read uploaded file: " + ex.getMessage());
        }

        InvoiceScanLog.ExtractionEngine engineUsed = InvoiceScanLog.ExtractionEngine.PDFBOX_DIGITAL;
        InvoiceOcrDtos.GeminiExtractedInvoice extracted;
        String apiKey = resolveEffectiveKey(settings);

        try {
            if (isPdf) {
                try (PDDocument doc = Loader.loadPDF(rawBytes)) {
                    PDFTextStripper stripper = new PDFTextStripper();
                    String pdfText = stripper.getText(doc);
                    boolean digitalTextPresent = pdfText != null && pdfText.replaceAll("\\s+", "").length() >= 120;

                    if (apiKey != null && !apiKey.isBlank()) {
                        // Priority routing: Gemini Vision multimodal handles multi-line brand/salt/manufacturer cells accurately even on digital PDFs.
                        try {
                            PDFRenderer renderer = new PDFRenderer(doc);
                            int pageCount = Math.min(doc.getNumberOfPages(), MAX_RENDERED_PDF_PAGES);
                            List<byte[]> renderedPages = new ArrayList<>(pageCount);
                            for (int i = 0; i < pageCount; i++) {
                                BufferedImage bim = renderer.renderImageWithDPI(i, 150f, ImageType.RGB);
                                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                                ImageIO.write(bim, "png", baos);
                                renderedPages.add(baos.toByteArray());
                            }
                            extracted = geminiVisionClient.extractFromImages(
                                    apiKey,
                                    settings.getPreferredVisionModel(),
                                    renderedPages,
                                    "image/png",
                                    digitalTextPresent ? pdfText : null
                            );
                            engineUsed = InvoiceScanLog.ExtractionEngine.GEMINI_2_5_FLASH;
                        } catch (Exception geminiEx) {
                            if (!digitalTextPresent) {
                                throw geminiEx;
                            }
                            extracted = DigitalPdfInvoiceParser.parseDocument(doc, pdfText);
                            engineUsed = InvoiceScanLog.ExtractionEngine.PDFBOX_DIGITAL;
                        }
                    } else if (digitalTextPresent) {
                        extracted = DigitalPdfInvoiceParser.parseDocument(doc, pdfText);
                        engineUsed = InvoiceScanLog.ExtractionEngine.PDFBOX_DIGITAL;
                    } else {
                        requireGeminiKey(apiKey);
                        throw new BusinessRuleException("GEMINI_KEY_REQUIRED", "Scanned PDF requires a Gemini API key.");
                    }
                }
            } else {
                String requiredKey = requireGeminiKey(apiKey);
                extracted = geminiVisionClient.extractFromImages(
                        requiredKey,
                        settings.getPreferredVisionModel(),
                        List.of(rawBytes),
                        imageMime,
                        null
                );
                engineUsed = InvoiceScanLog.ExtractionEngine.GEMINI_2_5_FLASH;
            }
        } catch (BusinessRuleException ex) {
            recordFailedScanLog(tenantId, user, fileName, engineUsed, ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            recordFailedScanLog(tenantId, user, fileName, engineUsed, ex.getMessage());
            throw new BusinessRuleException("INVOICE_SCAN_FAILED", "Failed to parse invoice file: " + ex.getMessage());
        }

        List<MedicineItem> activeCatalog = medicineRepository.findAll().stream()
                .filter(m -> tenantId.equals(m.getTenantId()) && m.isActive())
                .toList();
        List<Supplier> suppliers = supplierRepository.findByTenantIdOrderByNameAsc(tenantId);

        Long matchedSupplierId = matchSupplierId(extracted.supplierName(), suppliers);
        List<InvoiceOcrDtos.ScannedInvoiceLineDto> matchedLines = new ArrayList<>();
        BigDecimal computedTotal = BigDecimal.ZERO;

        List<InvoiceOcrDtos.GeminiExtractedLine> rawLines = extracted.lineItems() != null ? extracted.lineItems() : List.of();
        for (int idx = 0; idx < rawLines.size(); idx++) {
            InvoiceOcrDtos.ScannedInvoiceLineDto line = evaluateLine(idx + 1, rawLines.get(idx), activeCatalog);
            matchedLines.add(line);
            computedTotal = computedTotal.add(line.expectedLineTotal());
        }

        computedTotal = computedTotal.setScale(2, RoundingMode.HALF_UP);
        BigDecimal printedTotal = extracted.printedGrandTotal() != null
                ? extracted.printedGrandTotal().setScale(2, RoundingMode.HALF_UP)
                : null;
        BigDecimal discrepancy = printedTotal != null
                ? printedTotal.subtract(computedTotal).abs().setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        UUID scanId = UUID.randomUUID();
        InvoiceScanLog logRow = new InvoiceScanLog();
        logRow.setId(scanId);
        logRow.setTenantId(tenantId);
        logRow.setUploadedByUserId(user.id());
        logRow.setUploadedByUsername(user.username());
        logRow.setFileName(fileName);
        logRow.setExtractionEngine(engineUsed);
        logRow.setItemsDetected(matchedLines.size());
        logRow.setStatus(InvoiceScanLog.ScanStatus.PARSED_PENDING_REVIEW);
        logRow.setCreatedAt(Instant.now());
        scanLogRepository.saveAndFlush(logRow);

        settings.setMonthlyScanCount(settings.getMonthlyScanCount() + 1);
        settings.setUpdatedAt(Instant.now());
        aiSettingsRepository.saveAndFlush(settings);

        return new InvoiceOcrDtos.InvoiceScanResponse(
                scanId,
                fileName,
                engineUsed,
                matchedSupplierId,
                extracted.supplierName(),
                extracted.supplierInvoiceNumber(),
                DigitalPdfInvoiceParser.parseFlexibleDate(extracted.invoiceDate()),
                printedTotal,
                computedTotal,
                discrepancy,
                matchedLines.size(),
                matchedLines
        );
    }

    @Transactional
    public InventoryDtos.PurchaseInvoiceDto commitScannedPurchase(InvoiceOcrDtos.CommitScannedPurchaseRequest req) {
        UUID tenantId = SecurityUtils.currentTenantId();

        Long supplierId = req.supplierId();
        if (supplierId == null) {
            String newName = req.createNewSupplierName() != null ? req.createNewSupplierName().trim() : "";
            if (newName.isBlank()) {
                throw new BusinessRuleException("SUPPLIER_REQUIRED", "Select an existing supplier or provide a new supplier name.");
            }
            Optional<Supplier> existing = supplierRepository.findByTenantIdOrderByNameAsc(tenantId).stream()
                    .filter(s -> s.getName().equalsIgnoreCase(newName))
                    .findFirst();
            supplierId = existing.map(Supplier::getId)
                    .orElseGet(() -> inventoryService.createSupplier(
                            new InventoryDtos.CreateSupplierRequest(newName, "", "", "", "")
                    ).id());
        }

        List<InventoryDtos.CreatePurchaseLineRequest> purchaseLines = new ArrayList<>(req.items().size());
        int createdCatalogCount = 0;

        for (int i = 0; i < req.items().size(); i++) {
            InvoiceOcrDtos.CommitScannedLineRequest row = req.items().get(i);
            Long itemId = row.existingMedicineId();

            if (row.createNewCatalogItem() || itemId == null) {
                String brand = row.brandName() != null ? row.brandName().trim() : "";
                if (brand.isBlank()) {
                    throw new BusinessRuleException("MEDICINE_NAME_REQUIRED", "Brand name is required when quick-creating medicine on row " + (i + 1));
                }
                String salt = row.genericSalt() != null && !row.genericSalt().isBlank() ? row.genericSalt().trim() : brand;
                DosageForm dosageForm = row.dosageForm() != null ? row.dosageForm() : DosageForm.TABLET;
                UnitType unitType = row.unitType() != null ? row.unitType() : inferDefaultUnit(dosageForm);
                int unitsPerPack = row.unitsPerPack() != null ? Math.max(1, row.unitsPerPack()) : 10;
                BigDecimal taxRate = row.taxRatePercent() != null ? row.taxRatePercent() : BigDecimal.ZERO;
                DrugSchedule schedule = row.drugSchedule() != null ? row.drugSchedule() : DrugSchedule.GENERAL;
                String manufacturer = row.manufacturer() != null && !row.manufacturer().isBlank() ? row.manufacturer().trim() : "Wholesale Entry";
                String sku = row.sku() != null && !row.sku().isBlank()
                        ? row.sku().trim().toUpperCase(Locale.ROOT)
                        : generateUniqueSku(tenantId, brand);

                CatalogDtos.MedicineItemDto createdMed = catalogService.createMedicine(new CatalogDtos.UpsertMedicineRequest(
                        sku,
                        null,
                        brand,
                        salt,
                        manufacturer,
                        dosageForm,
                        unitType,
                        unitsPerPack,
                        "HSN-3004",
                        taxRate,
                        schedule,
                        20,
                        true
                ));
                itemId = createdMed.id();
                createdCatalogCount++;
            }

            purchaseLines.add(new InventoryDtos.CreatePurchaseLineRequest(
                    itemId,
                    row.batchNumber().trim().toUpperCase(Locale.ROOT),
                    row.expiryDate(),
                    row.packQuantity(),
                    row.freePackQuantity(),
                    row.purchaseRatePerPack(),
                    row.mrpPerPack()
            ));
        }

        String notePrefix = "[AI-OCR Verified] ";
        String finalNotes = req.notes() != null && !req.notes().isBlank()
                ? notePrefix + req.notes().trim()
                : "Verified & committed via Hybrid AI Invoice Scanner";

        InventoryDtos.PurchaseInvoiceDto savedPurchase = inventoryService.recordPurchase(
                new InventoryDtos.CreatePurchaseInvoiceRequest(
                        supplierId,
                        req.invoiceNumber().trim(),
                        req.invoiceDate(),
                        finalNotes,
                        purchaseLines
                )
        );

        if (req.scanId() != null) {
            scanLogRepository.findByIdAndTenantId(req.scanId(), tenantId).ifPresent(scanLog -> {
                scanLog.setStatus(InvoiceScanLog.ScanStatus.COMMITTED_TO_PURCHASE);
                scanLog.setCommittedPurchaseId(savedPurchase.id());
                scanLogRepository.saveAndFlush(scanLog);
            });
        }

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.AI_INVOICE_COMMITTED,
                "PurchaseInvoice",
                String.valueOf(savedPurchase.id()),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Committed AI-scanned invoice " + savedPurchase.invoiceNumber()
                        + " (" + savedPurchase.items().size() + " batches, " + createdCatalogCount + " new medicines created)",
                null,
                Map.of(
                        "purchaseId", savedPurchase.id(),
                        "invoiceNumber", savedPurchase.invoiceNumber(),
                        "newCatalogItems", createdCatalogCount
                )
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "PURCHASE_ADDED"));

        return savedPurchase;
    }

    private InvoiceOcrDtos.ScannedInvoiceLineDto evaluateLine(
            int index,
            InvoiceOcrDtos.GeminiExtractedLine raw,
            List<MedicineItem> catalog
    ) {
        String rawName = raw.rawMedicineName() != null && !raw.rawMedicineName().isBlank()
                ? raw.rawMedicineName().trim()
                : "Scanned Item " + index;

        List<InvoiceOcrDtos.CatalogMatchSuggestion> suggestions = rankCatalogMatches(rawName, raw.genericSaltGuess(), catalog);
        InvoiceOcrDtos.CatalogMatchSuggestion topMatch = suggestions.isEmpty() ? null : suggestions.getFirst();
        boolean matchedStrong = topMatch != null && topMatch.score() >= 0.62;

        LocalDate expiry = DigitalPdfInvoiceParser.parseFlexibleDate(raw.expiryDate());
        LocalDate today = LocalDate.now();

        String batch = raw.batchNumber() != null ? raw.batchNumber().trim().toUpperCase(Locale.ROOT) : "";
        int packs = Math.max(0, raw.packQuantity());
        int free = Math.max(0, raw.freePackQuantity());
        int unitsPerPack = matchedStrong
                ? topMatch.unitsPerPack()
                : Math.max(1, raw.unitsPerPack());
        DosageForm dosageGuess = parseDosageForm(raw.dosageFormGuess(), matchedStrong ? topMatch.dosageForm() : DosageForm.TABLET);
        UnitType unitTypeGuess = matchedStrong ? topMatch.unitType() : inferDefaultUnit(dosageGuess);

        BigDecimal rate = raw.purchaseRatePerPack() != null ? raw.purchaseRatePerPack().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        BigDecimal mrp = raw.mrpPerPack() != null ? raw.mrpPerPack().setScale(2, RoundingMode.HALF_UP) : rate;
        BigDecimal discountPct = raw.discountPercent() != null ? raw.discountPercent().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        BigDecimal taxPct = matchedStrong
                ? topMatch.taxRatePercent()
                : (raw.taxRatePercent() != null ? raw.taxRatePercent().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO);

        BigDecimal gross = rate.multiply(BigDecimal.valueOf(packs));
        BigDecimal afterDiscount = gross.multiply(HUNDRED.subtract(discountPct)).divide(HUNDRED, 4, RoundingMode.HALF_UP);
        BigDecimal expectedTotal = afterDiscount.multiply(HUNDRED.add(taxPct)).divide(HUNDRED, 2, RoundingMode.HALF_UP);

        BigDecimal printedTotal = raw.printedLineTotal() != null ? raw.printedLineTotal().setScale(2, RoundingMode.HALF_UP) : null;
        boolean mathMismatch = printedTotal != null
                && printedTotal.subtract(expectedTotal).abs().compareTo(MATH_TOLERANCE) > 0
                && printedTotal.subtract(afterDiscount.setScale(2, RoundingMode.HALF_UP)).abs().compareTo(MATH_TOLERANCE) > 0;

        InvoiceOcrDtos.RowConfidenceStatus status;
        String reason;

        if (batch.isBlank() || expiry == null || !expiry.isAfter(today) || (packs + free) <= 0) {
            status = InvoiceOcrDtos.RowConfidenceStatus.BLOCKED_RED;
            if (batch.isBlank()) reason = "Missing batch number";
            else if (expiry == null) reason = "Unreadable expiry date (enter YYYY-MM-DD)";
            else if (!expiry.isAfter(today)) reason = "Expired or invalid expiry (" + expiry + ")";
            else reason = "Pack quantity must be >= 1";
        } else if (!matchedStrong || mathMismatch) {
            status = InvoiceOcrDtos.RowConfidenceStatus.NEEDS_REVIEW_AMBER;
            reason = !matchedStrong
                    ? "New or low-confidence catalog match — confirm existing medicine or quick-create"
                    : "Printed line total (" + printedTotal + ") differs from expected (" + expectedTotal + ")";
        } else {
            status = InvoiceOcrDtos.RowConfidenceStatus.READY_GREEN;
            reason = topMatch.score() >= 0.98
                    ? "Exact catalog match (" + topMatch.sku() + ")"
                    : String.format(Locale.US, "Fuzzy matched %.0f%%", topMatch.score() * 100);
        }

        return new InvoiceOcrDtos.ScannedInvoiceLineDto(
                "ocr-" + index,
                rawName,
                raw.genericSaltGuess() != null ? raw.genericSaltGuess().trim() : (matchedStrong ? topMatch.genericSalt() : ""),
                dosageGuess,
                unitTypeGuess,
                unitsPerPack,
                batch,
                expiry,
                packs,
                free,
                mrp,
                rate,
                discountPct,
                taxPct,
                printedTotal,
                expectedTotal,
                status,
                reason,
                matchedStrong ? topMatch.id() : null,
                topMatch != null ? topMatch.score() : 0.0,
                !matchedStrong,
                suggestions,
                raw.manufacturerGuess() != null ? raw.manufacturerGuess().trim() : null
        );
    }

    private static final Set<String> DOSAGE_NOISE_WORDS = Set.of(
            "tablet", "tablets", "tab", "tabs", "capsule", "capsules", "cap", "caps",
            "syrup", "syp", "suspension", "susp", "injection", "inj", "cream", "ointment",
            "gel", "drops", "drop", "strip", "strips", "bottle", "pack", "vial", "pcs",
            "100ml", "200ml", "60ml", "50ml", "30ml", "10ml", "15ml"
    );

    private List<InvoiceOcrDtos.CatalogMatchSuggestion> rankCatalogMatches(
            String rawName,
            @Nullable String genericSaltGuess,
            List<MedicineItem> catalog
    ) {
        String normTarget = normalizeText(rawName);
        String strippedTarget = stripDosageNoise(normTarget);
        String compactTarget = strippedTarget.replace(" ", "");
        Set<String> targetTokens = Arrays.stream(strippedTarget.split("\\s+"))
                .filter(s -> !s.isBlank() && (s.length() >= 2 || s.matches("\\d+")))
                .collect(Collectors.toSet());

        List<InvoiceOcrDtos.CatalogMatchSuggestion> scored = new ArrayList<>();
        for (MedicineItem m : catalog) {
            String normBrand = normalizeText(m.getBrandName());
            String strippedBrand = stripDosageNoise(normBrand);
            String compactBrand = strippedBrand.replace(" ", "");
            double score;
            if (m.getSku().equalsIgnoreCase(rawName.trim())
                    || (m.getBarcode() != null && m.getBarcode().equalsIgnoreCase(rawName.trim()))) {
                score = 1.00;
            } else if (m.getBrandName().equalsIgnoreCase(rawName.trim())
                    || normBrand.replace(" ", "").equals(normTarget.replace(" ", ""))) {
                score = 0.98;
            } else if (!compactBrand.isEmpty() && compactBrand.equals(compactTarget)) {
                score = 0.96;
            } else {
                String normSalt = normalizeText(m.getGenericSalt());
                double brandSim = Math.max(similarity(normTarget, normBrand), similarity(strippedTarget, strippedBrand));
                double saltSim = genericSaltGuess != null && !genericSaltGuess.isBlank()
                        ? similarity(normalizeText(genericSaltGuess), normSalt)
                        : similarity(strippedTarget, normSalt) * 0.85;
                long sharedTokens = Arrays.stream(strippedBrand.split("\\s+"))
                        .filter(targetTokens::contains)
                        .count();
                double tokenBoost = targetTokens.isEmpty() ? 0.0 : (double) sharedTokens / Math.max(targetTokens.size(), 1) * 0.25;
                score = Math.min(0.95, Math.max(brandSim, saltSim) + tokenBoost);
            }

            if (score >= 0.28) {
                scored.add(new InvoiceOcrDtos.CatalogMatchSuggestion(
                        Objects.requireNonNull(m.getId()),
                        m.getSku(),
                        m.getBrandName(),
                        m.getGenericSalt(),
                        m.getDosageForm(),
                        m.getUnitType(),
                        m.getUnitsPerPack(),
                        m.getTaxRatePercent(),
                        Math.round(score * 100.0) / 100.0
                ));
            }
        }
        return scored.stream()
                .sorted(Comparator.comparingDouble(InvoiceOcrDtos.CatalogMatchSuggestion::score).reversed())
                .limit(3)
                .toList();
    }

    private static double similarity(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        if (a.contains(b) || b.contains(a)) {
            return (double) Math.min(a.length(), b.length()) / Math.max(a.length(), b.length()) * 0.92;
        }
        int maxLen = Math.max(a.length(), b.length());
        int dist = levenshtein(a, b);
        return Math.max(0.0, 1.0 - (double) dist / maxLen);
    }

    private static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int[] curr = new int[b.length() + 1];
            curr[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            prev = curr;
        }
        return prev[b.length()];
    }

    private static String normalizeText(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\s]", " ").replaceAll("\\s+", " ").trim();
    }

    private static String stripDosageNoise(String norm) {
        String joined = Arrays.stream(norm.split("\\s+"))
                .filter(t -> !t.isBlank() && !DOSAGE_NOISE_WORDS.contains(t))
                .collect(Collectors.joining(" "))
                .trim();
        return joined.isEmpty() ? norm : joined;
    }

    private static @Nullable Long matchSupplierId(@Nullable String extractedName, List<Supplier> suppliers) {
        if (extractedName == null || extractedName.isBlank()) {
            return suppliers.isEmpty() ? null : suppliers.getFirst().getId();
        }
        String norm = normalizeText(extractedName);
        for (Supplier s : suppliers) {
            if (normalizeText(s.getName()).equals(norm) || normalizeText(s.getName()).contains(norm) || norm.contains(normalizeText(s.getName()))) {
                return s.getId();
            }
        }
        return suppliers.isEmpty() ? null : suppliers.getFirst().getId();
    }

    private String generateUniqueSku(UUID tenantId, String brandName) {
        String prefix = brandName.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (prefix.length() > 6) prefix = prefix.substring(0, 6);
        if (prefix.isBlank()) prefix = "MED";
        for (int i = 1; i < 1000; i++) {
            String candidate = "AI-" + prefix + "-" + String.format("%03d", i);
            if (!medicineRepository.existsByTenantIdAndSkuIgnoreCase(tenantId, candidate)) {
                return candidate;
            }
        }
        return "AI-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private void recordFailedScanLog(
            UUID tenantId,
            AuthenticatedUser user,
            String fileName,
            InvoiceScanLog.ExtractionEngine engine,
            @Nullable String message
    ) {
        InvoiceScanLog row = new InvoiceScanLog();
        row.setId(UUID.randomUUID());
        row.setTenantId(tenantId);
        row.setUploadedByUserId(user.id());
        row.setUploadedByUsername(user.username());
        row.setFileName(fileName);
        row.setExtractionEngine(engine);
        row.setItemsDetected(0);
        row.setStatus(InvoiceScanLog.ScanStatus.FAILED);
        row.setErrorMessage(message);
        row.setCreatedAt(Instant.now());
        scanLogRepository.saveAndFlush(row);
    }

    private TenantAiSettings defaultSettingsEntity(UUID tenantId) {
        TenantAiSettings s = new TenantAiSettings();
        s.setTenantId(tenantId);
        s.setAiScannerEnabled(true);
        s.setPreferredVisionModel(defaultModel);
        s.setMonthlyScanCount(0);
        s.setUpdatedAt(Instant.now());
        return s;
    }

    private @Nullable String resolveEffectiveKey(TenantAiSettings settings) {
        String custom = decryptCustomKey(settings);
        if (custom != null && !custom.isBlank()) {
            return custom;
        }
        return envFallbackGeminiKey.isBlank() ? null : envFallbackGeminiKey;
    }

    private @Nullable String decryptCustomKey(TenantAiSettings settings) {
        String enc = settings.getGeminiApiKeyEncrypted();
        if (enc == null || enc.isBlank()) {
            return null;
        }
        return cryptoService.decryptSecret(enc);
    }

    private String requireGeminiKey(@Nullable String key) {
        if (key == null || key.isBlank()) {
            throw new BusinessRuleException(
                    "GEMINI_KEY_REQUIRED",
                    "Scanned PDFs and invoice photos require a free Google AI Studio Gemini API key. Add yours under Store & Backups -> AI Invoice Scanner."
            );
        }
        return key;
    }

    private static String maskKey(String key) {
        if (key.length() <= 8) return "••••••••";
        return key.substring(0, 4) + "••••••••" + key.substring(key.length() - 4);
    }

    private static @Nullable String detectImageMime(String lowerName, String contentType) {
        if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") || contentType.contains("jpeg")) {
            return "image/jpeg";
        }
        if (lowerName.endsWith(".png") || contentType.contains("png")) {
            return "image/png";
        }
        if (lowerName.endsWith(".webp") || contentType.contains("webp")) {
            return "image/webp";
        }
        return null;
    }

    private static DosageForm parseDosageForm(@Nullable String raw, DosageForm fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        for (DosageForm df : DosageForm.values()) {
            if (upper.contains(df.name())) return df;
        }
        return fallback;
    }

    private static UnitType inferDefaultUnit(DosageForm df) {
        return switch (df) {
            case TABLET, CAPSULE -> UnitType.STRIP;
            case SYRUP -> UnitType.BOTTLE;
            case INJECTION, SURGICAL, OTC -> UnitType.PIECE;
        };
    }
}
