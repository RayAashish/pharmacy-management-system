package com.raysi.pharmaflow.billing.service;

import com.raysi.pharmaflow.billing.dto.ShiftDtos;
import com.raysi.pharmaflow.billing.model.BillPayment;
import com.raysi.pharmaflow.billing.model.CounterShift;
import com.raysi.pharmaflow.billing.model.PaymentMode;
import com.raysi.pharmaflow.billing.model.SalesBill;
import com.raysi.pharmaflow.billing.repository.CounterShiftRepository;
import com.raysi.pharmaflow.billing.repository.SalesBillRepository;
import com.raysi.pharmaflow.billing.repository.SalesReturnRepository;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.customer.service.CustomerService;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class ShiftServiceImpl implements ShiftService {

    private final CounterShiftRepository shiftRepository;
    private final SalesBillRepository salesBillRepository;
    private final SalesReturnRepository salesReturnRepository;
    private final CustomerService customerService;
    private final TenantService tenantService;
    private final ApplicationEventPublisher eventPublisher;

    public ShiftServiceImpl(
            CounterShiftRepository shiftRepository,
            SalesBillRepository salesBillRepository,
            SalesReturnRepository salesReturnRepository,
            CustomerService customerService,
            TenantService tenantService,
            ApplicationEventPublisher eventPublisher
    ) {
        this.shiftRepository = shiftRepository;
        this.salesBillRepository = salesBillRepository;
        this.salesReturnRepository = salesReturnRepository;
        this.customerService = customerService;
        this.tenantService = tenantService;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional(readOnly = true)
    public ShiftDtos.ActiveShiftStatusDto getActiveShiftStatus() {
        UUID tenantId = SecurityUtils.currentTenantId();
        TenantDtos.TerminalDto terminal = tenantService.resolveCurrentTerminal();
        TenantDtos.StoreSettingsDto settings = tenantService.getStoreSettings();
        CounterShift openShift = shiftRepository
                .findFirstByTenantIdAndTerminalIdAndStatus(tenantId, terminal.id(), "OPEN")
                .orElse(null);

        if (openShift == null) {
            return new ShiftDtos.ActiveShiftStatusDto(false, null, terminal, settings);
        }

        ShiftMetrics live = computeMetrics(tenantId, openShift, Instant.now());
        ShiftDtos.CounterShiftDto dto = toDto(openShift, live, settings);
        return new ShiftDtos.ActiveShiftStatusDto(true, dto, terminal, settings);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShiftDtos.CounterShiftDto> listShifts() {
        UUID tenantId = SecurityUtils.currentTenantId();
        TenantDtos.StoreSettingsDto settings = tenantService.getStoreSettings();
        Instant now = Instant.now();
        return shiftRepository.findTop50ByTenantIdOrderByOpenedAtDesc(tenantId).stream()
                .map(s -> {
                    if ("OPEN".equals(s.getStatus())) {
                        return toDto(s, computeMetrics(tenantId, s, now), settings);
                    }
                    return toPersistedDto(s, settings);
                })
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ShiftDtos.CounterShiftDto getShift(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        CounterShift shift = shiftRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Shift not found: " + id));
        TenantDtos.StoreSettingsDto settings = tenantService.getStoreSettings();
        if ("OPEN".equals(shift.getStatus())) {
            return toDto(shift, computeMetrics(tenantId, shift, Instant.now()), settings);
        }
        return toPersistedDto(shift, settings);
    }

    @Override
    @Transactional
    public ShiftDtos.CounterShiftDto openShift(ShiftDtos.OpenShiftRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        TenantDtos.TerminalDto terminal = tenantService.resolveCurrentTerminal();
        if (shiftRepository.findFirstByTenantIdAndTerminalIdAndStatus(tenantId, terminal.id(), "OPEN").isPresent()) {
            throw new BusinessRuleException(
                    "SHIFT_ALREADY_OPEN",
                    "An active cash drawer shift is already open on " + terminal.displayName()
            );
        }
        TenantDtos.StoreSettingsDto settings = tenantService.getStoreSettings();
        Long seq = shiftRepository.nextShiftSequenceForTenant(tenantId);
        String shiftNumber = "SHF-" + settings.fiscalYearCode() + "-" + String.format("%06d", seq);

        BigDecimal openingFloat = request.openingCashFloat().setScale(2, RoundingMode.HALF_UP);
        BigDecimal openingInrFloat = request.openingInrFloat() != null
                ? request.openingInrFloat().setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        Instant now = Instant.now();
        String actor = SecurityUtils.currentUsername();

        CounterShift shift = new CounterShift();
        shift.setTenantId(tenantId);
        shift.setShiftNumber(shiftNumber);
        shift.setTerminalId(terminal.id());
        shift.setTerminalCode(terminal.code());
        shift.setTerminalDisplayName(terminal.displayName());
        shift.setOpenedByUsername(actor);
        shift.setStatus("OPEN");
        shift.setOpeningCashFloat(openingFloat);
        shift.setExpectedCash(openingFloat);
        shift.setOpeningInrFloat(openingInrFloat);
        shift.setExpectedInrCash(openingInrFloat);
        shift.setNotes(request.notes() != null ? request.notes().trim() : "");
        shift.setOpenedAt(now);

        CounterShift saved = shiftRepository.saveAndFlush(shift);
        ShiftDtos.CounterShiftDto dto = toPersistedDto(saved, settings);

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.SHIFT_OPENED,
                "CounterShift",
                String.valueOf(saved.getId()),
                actor,
                terminal.code(),
                "Opened cash shift " + shiftNumber + " on '" + terminal.displayName() + "' with float " + openingFloat,
                null,
                dto
        ));

        return dto;
    }

    @Override
    @Transactional
    public ShiftDtos.CounterShiftDto closeShift(Long id, ShiftDtos.CloseShiftRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        CounterShift shift = shiftRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Shift not found: " + id));
        if (!"OPEN".equals(shift.getStatus())) {
            throw new BusinessRuleException("SHIFT_ALREADY_CLOSED", "Shift " + shift.getShiftNumber() + " is already closed.");
        }

        Instant closedAt = Instant.now();
        String actor = SecurityUtils.currentUsername();
        TenantDtos.StoreSettingsDto settings = tenantService.getStoreSettings();
        ShiftMetrics metrics = computeMetrics(tenantId, shift, closedAt);
        BigDecimal counted = request.countedCash().setScale(2, RoundingMode.HALF_UP);
        BigDecimal variance = counted.subtract(metrics.expectedCash()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal countedInr = request.countedInrCash() != null
                ? request.countedInrCash().setScale(2, RoundingMode.HALF_UP)
                : metrics.expectedInrCash();
        BigDecimal inrVariance = countedInr.subtract(metrics.expectedInrCash()).setScale(2, RoundingMode.HALF_UP);

        shift.setStatus("CLOSED");
        shift.setClosedByUsername(actor);
        shift.setClosedAt(closedAt);
        shift.setCashSalesTotal(metrics.cashSales());
        shift.setQrSalesTotal(metrics.qrSales());
        shift.setCardSalesTotal(metrics.cardSales());
        shift.setCreditSalesTotal(metrics.creditSales());
        shift.setCashRefundsTotal(metrics.cashRefunds());
        shift.setCreditRepaymentsCashTotal(metrics.cashRepayments());
        shift.setExpectedCash(metrics.expectedCash());
        shift.setCountedCash(counted);
        shift.setCashVariance(variance);
        shift.setInrCashReceivedTotal(metrics.inrCashReceived());
        shift.setInrChangeReturnedTotal(metrics.inrChangeReturned());
        shift.setExpectedInrCash(metrics.expectedInrCash());
        shift.setCountedInrCash(countedInr);
        shift.setInrCashVariance(inrVariance);
        if (request.notes() != null && !request.notes().isBlank()) {
            shift.setNotes(shift.getNotes().isBlank() ? request.notes().trim() : shift.getNotes() + " | Close: " + request.notes().trim());
        }

        CounterShift saved = shiftRepository.saveAndFlush(shift);
        ShiftDtos.CounterShiftDto dto = toPersistedDto(saved, settings);

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.SHIFT_CLOSED,
                "CounterShift",
                String.valueOf(saved.getId()),
                actor,
                shift.getTerminalCode(),
                "Closed Z-Report " + shift.getShiftNumber() + " on '" + shift.getTerminalDisplayName()
                        + "' (Expected " + metrics.expectedCash() + ", Counted " + counted + ", Variance " + variance + ")",
                null,
                dto
        ));

        return dto;
    }

    private ShiftMetrics computeMetrics(UUID tenantId, CounterShift shift, Instant windowEnd) {
        List<SalesBill> bills = salesBillRepository.findFinalizedForTerminalBetween(
                tenantId,
                shift.getTerminalId(),
                shift.getTerminalCode(),
                shift.getOpenedAt(),
                windowEnd
        );

        BigDecimal cashSales = BigDecimal.ZERO;
        BigDecimal nprCashDrawerDelta = BigDecimal.ZERO;
        BigDecimal inrCashReceived = BigDecimal.ZERO;
        BigDecimal inrChangeReturned = BigDecimal.ZERO;
        BigDecimal qrSales = BigDecimal.ZERO;
        BigDecimal cardSales = BigDecimal.ZERO;
        BigDecimal creditSales = BigDecimal.ZERO;

        for (SalesBill b : bills) {
            BigDecimal billNprCashPaid = BigDecimal.ZERO;
            BigDecimal billInrCashPaid = BigDecimal.ZERO;
            BigDecimal billInrCashBaseEquiv = BigDecimal.ZERO;
            for (BillPayment p : b.getPayments()) {
                switch (p.getPaymentMode()) {
                    case CASH -> {
                        if ("INR".equalsIgnoreCase(p.getTenderCurrency())) {
                            billInrCashPaid = billInrCashPaid.add(p.getTenderAmount());
                            billInrCashBaseEquiv = billInrCashBaseEquiv.add(p.getAmount());
                        } else {
                            billNprCashPaid = billNprCashPaid.add(p.getAmount());
                        }
                    }
                    case QR_DIGITAL -> qrSales = qrSales.add(p.getAmount());
                    case CARD -> cardSales = cardSales.add(p.getAmount());
                    case CREDIT_ACCOUNT -> creditSales = creditSales.add(p.getAmount());
                }
            }
            BigDecimal totalPhysicalCashBaseEquiv = billNprCashPaid.add(billInrCashBaseEquiv);
            BigDecimal baseChangeCapped = b.getChangeAmount().min(totalPhysicalCashBaseEquiv);
            cashSales = cashSales.add(totalPhysicalCashBaseEquiv.subtract(baseChangeCapped));

            if ("INR".equalsIgnoreCase(b.getChangeGivenCurrency()) && b.getChangeGivenAmount().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal inrChange = b.getChangeGivenAmount().min(billInrCashPaid);
                inrCashReceived = inrCashReceived.add(billInrCashPaid);
                inrChangeReturned = inrChangeReturned.add(inrChange);
                nprCashDrawerDelta = nprCashDrawerDelta.add(billNprCashPaid);
            } else {
                inrCashReceived = inrCashReceived.add(billInrCashPaid);
                nprCashDrawerDelta = nprCashDrawerDelta.add(billNprCashPaid.subtract(baseChangeCapped));
            }
        }

        BigDecimal cashRefunds = salesReturnRepository.sumCashRefundsForTerminalBetween(
                tenantId,
                shift.getTerminalId(),
                shift.getTerminalCode(),
                shift.getOpenedAt(),
                windowEnd
        );

        BigDecimal cashRepayments = customerService.sumCashRepaymentsForTerminalBetween(
                tenantId,
                shift.getTerminalId(),
                shift.getTerminalCode(),
                shift.getOpenedAt(),
                windowEnd
        );

        BigDecimal expectedCash = shift.getOpeningCashFloat()
                .add(nprCashDrawerDelta)
                .add(cashRepayments)
                .subtract(cashRefunds)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal expectedInrCash = shift.getOpeningInrFloat()
                .add(inrCashReceived)
                .subtract(inrChangeReturned)
                .setScale(2, RoundingMode.HALF_UP);

        return new ShiftMetrics(
                cashSales.setScale(2, RoundingMode.HALF_UP),
                qrSales.setScale(2, RoundingMode.HALF_UP),
                cardSales.setScale(2, RoundingMode.HALF_UP),
                creditSales.setScale(2, RoundingMode.HALF_UP),
                cashRefunds.setScale(2, RoundingMode.HALF_UP),
                cashRepayments.setScale(2, RoundingMode.HALF_UP),
                expectedCash,
                inrCashReceived.setScale(2, RoundingMode.HALF_UP),
                inrChangeReturned.setScale(2, RoundingMode.HALF_UP),
                expectedInrCash
        );
    }

    private ShiftDtos.CounterShiftDto toDto(
            CounterShift s,
            ShiftMetrics m,
            TenantDtos.StoreSettingsDto settings
    ) {
        return new ShiftDtos.CounterShiftDto(
                Objects.requireNonNull(s.getId()),
                s.getShiftNumber(),
                s.getTerminalId(),
                s.getTerminalCode(),
                s.getTerminalDisplayName(),
                s.getOpenedByUsername(),
                s.getClosedByUsername(),
                s.getStatus(),
                s.getOpeningCashFloat(),
                m.expectedCash(),
                s.getCountedCash(),
                s.getCashVariance(),
                m.cashSales(),
                m.qrSales(),
                m.cardSales(),
                m.creditSales(),
                m.cashRefunds(),
                m.cashRepayments(),
                s.getNotes(),
                s.getOpenedAt(),
                s.getClosedAt(),
                settings,
                s.getOpeningInrFloat(),
                m.expectedInrCash(),
                s.getCountedInrCash(),
                s.getInrCashVariance(),
                m.inrCashReceived(),
                m.inrChangeReturned()
        );
    }

    private ShiftDtos.CounterShiftDto toPersistedDto(CounterShift s, TenantDtos.StoreSettingsDto settings) {
        return new ShiftDtos.CounterShiftDto(
                Objects.requireNonNull(s.getId()),
                s.getShiftNumber(),
                s.getTerminalId(),
                s.getTerminalCode(),
                s.getTerminalDisplayName(),
                s.getOpenedByUsername(),
                s.getClosedByUsername(),
                s.getStatus(),
                s.getOpeningCashFloat(),
                s.getExpectedCash(),
                s.getCountedCash(),
                s.getCashVariance(),
                s.getCashSalesTotal(),
                s.getQrSalesTotal(),
                s.getCardSalesTotal(),
                s.getCreditSalesTotal(),
                s.getCashRefundsTotal(),
                s.getCreditRepaymentsCashTotal(),
                s.getNotes(),
                s.getOpenedAt(),
                s.getClosedAt(),
                settings,
                s.getOpeningInrFloat(),
                s.getExpectedInrCash(),
                s.getCountedInrCash(),
                s.getInrCashVariance(),
                s.getInrCashReceivedTotal(),
                s.getInrChangeReturnedTotal()
        );
    }

    private record ShiftMetrics(
            BigDecimal cashSales,
            BigDecimal qrSales,
            BigDecimal cardSales,
            BigDecimal creditSales,
            BigDecimal cashRefunds,
            BigDecimal cashRepayments,
            BigDecimal expectedCash,
            BigDecimal inrCashReceived,
            BigDecimal inrChangeReturned,
            BigDecimal expectedInrCash
    ) {}
}
