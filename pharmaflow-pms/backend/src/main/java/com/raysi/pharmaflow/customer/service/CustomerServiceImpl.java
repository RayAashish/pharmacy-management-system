package com.raysi.pharmaflow.customer.service;

import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.event.TenantDataChangedEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.AuthenticatedUser;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.compliance.dto.RevisionDtos;
import com.raysi.pharmaflow.compliance.service.UniversalRevisionService;
import com.raysi.pharmaflow.customer.dto.CustomerDtos;
import com.raysi.pharmaflow.customer.model.Customer;
import com.raysi.pharmaflow.customer.model.CustomerCreditPayment;
import com.raysi.pharmaflow.customer.model.CustomerRevisionHistory;
import com.raysi.pharmaflow.customer.repository.CustomerCreditPaymentRepository;
import com.raysi.pharmaflow.customer.repository.CustomerRepository;
import com.raysi.pharmaflow.customer.repository.CustomerRevisionHistoryRepository;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.model.UserAccount;
import com.raysi.pharmaflow.tenant.repository.UserAccountRepository;
import com.raysi.pharmaflow.tenant.service.TenantService;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class CustomerServiceImpl implements CustomerService {

    private static final Logger log = LoggerFactory.getLogger(CustomerServiceImpl.class);
    private static final BigDecimal DEFAULT_LIMIT = new BigDecimal("5000.00");
    private static final BigDecimal NEAR_LIMIT_THRESHOLD = new BigDecimal("0.80");
    private static final Set<String> REPAYMENT_MODES = Set.of(
            "CASH", "QR_DIGITAL", "CARD", "BANK_TRANSFER", "CHEQUE", "UPI_ONLINE", "FONEPAY_QR"
    );
    private static final Set<String> VALID_ID_DOC_TYPES = Set.of(
            "CITIZENSHIP", "NATIONAL_ID_CARD", "AADHAAR", "PAN_CARD", "VOTER_ID", "DRIVING_LICENSE", "PASSPORT"
    );
    private static final long SOFT_DELETE_RETENTION_DAYS = 90L;

    private final CustomerRepository customerRepository;
    private final CustomerRevisionHistoryRepository revisionRepository;
    private final CustomerCreditPaymentRepository paymentRepository;
    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final TenantService tenantService;
    private final UniversalRevisionService universalRevisionService;
    private final List<RefillNotificationProvider> refillProviders;
    private final ApplicationEventPublisher eventPublisher;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public CustomerServiceImpl(
            CustomerRepository customerRepository,
            CustomerRevisionHistoryRepository revisionRepository,
            CustomerCreditPaymentRepository paymentRepository,
            UserAccountRepository userAccountRepository,
            PasswordEncoder passwordEncoder,
            TenantService tenantService,
            UniversalRevisionService universalRevisionService,
            List<RefillNotificationProvider> refillProviders,
            ApplicationEventPublisher eventPublisher,
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper
    ) {
        this.customerRepository = customerRepository;
        this.revisionRepository = revisionRepository;
        this.paymentRepository = paymentRepository;
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.tenantService = tenantService;
        this.universalRevisionService = universalRevisionService;
        this.refillProviders = refillProviders;
        this.eventPublisher = eventPublisher;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerDtos.CustomerDto> listCustomers(@Nullable String q) {
        return listCustomers(q, "balance", "DESC", "ALL");
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerDtos.CustomerDto> listCustomers(
            @Nullable String q,
            @Nullable String sortBy,
            @Nullable String sortDir,
            @Nullable String filter
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String query = q != null ? q.trim() : "";
        String normalizedFilter = filter != null ? filter.trim().toUpperCase(Locale.ROOT) : "ALL";
        if ("DELETED".equals(normalizedFilter)) {
            return listDeletedCustomers(query);
        }

        Map<Long, Instant> activityMap = loadLastActivityByCustomer(tenantId);
        String normalizedSort = sortBy != null ? sortBy.trim().toLowerCase(Locale.ROOT) : "balance";
        boolean ascending = "ASC".equalsIgnoreCase(sortDir != null ? sortDir.trim() : ("name".equals(normalizedSort) ? "ASC" : "DESC"));

        Comparator<CustomerDtos.CustomerDto> comparator = switch (normalizedSort) {
            case "name" -> Comparator.comparing(c -> c.name().toLowerCase(Locale.ROOT));
            case "creditlimit", "credit_limit" -> Comparator.comparing(CustomerDtos.CustomerDto::creditLimit);
            case "availablecredit", "available_credit" -> Comparator.comparing(c -> c.creditLimit().subtract(c.creditBalance()));
            case "createdat", "created_at" -> Comparator.comparing(CustomerDtos.CustomerDto::createdAt);
            case "lastactivity", "last_activity" -> Comparator.comparing(
                    c -> c.lastTransactionAt() != null ? c.lastTransactionAt() : c.updatedAt()
            );
            default -> Comparator.comparing(CustomerDtos.CustomerDto::creditBalance);
        };
        if (!ascending) {
            comparator = comparator.reversed();
        }
        comparator = comparator.thenComparing(c -> c.name().toLowerCase(Locale.ROOT));

        return customerRepository.searchCustomers(tenantId, query).stream()
                .map(c -> toDto(c, activityMap.get(c.getId())))
                .filter(dto -> matchesFilter(dto, normalizedFilter))
                .sorted(comparator)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerDtos.CustomerDto> listDeletedCustomers(@Nullable String q) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String query = q != null ? q.trim() : "";
        Map<Long, Instant> activityMap = loadLastActivityByCustomer(tenantId);
        return customerRepository.searchDeletedCustomers(tenantId, query).stream()
                .map(c -> toDto(c, activityMap.get(c.getId())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerDtos.CustomerDto getCustomer(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Customer customer = loadCustomerIncludingDeleted(id, tenantId);
        Instant lastAt = loadLastActivityByCustomer(tenantId).get(id);
        return toDto(customer, lastAt);
    }

    @Override
    @Transactional
    public CustomerDtos.CustomerDto createCustomer(CustomerDtos.UpsertCustomerRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String countryCode = normalizeCountryCode(request.phoneCountryCode(), request.phone());
        String phone = normalizePhoneNumber(request.phone(), countryCode);
        if (!phone.isEmpty()
                && customerRepository.findByTenantIdAndPhoneCountryCodeAndPhoneAndDeletedAtIsNull(tenantId, countryCode, phone).isPresent()) {
            throw new BusinessRuleException(
                    HttpStatus.CONFLICT,
                    "DUPLICATE_CUSTOMER_PHONE",
                    "Customer already registered with phone: " + countryCode + " " + phone
            );
        }
        Customer customer = new Customer();
        customer.setTenantId(tenantId);
        applyFields(customer, request, countryCode, phone);
        Instant now = Instant.now();
        customer.setCreatedAt(now);
        customer.setUpdatedAt(now);
        Customer saved = customerRepository.saveAndFlush(customer);

        recordRevision(
                tenantId,
                Objects.requireNonNull(saved.getId()),
                "CREATED",
                Map.of(),
                snapshotOf(saved),
                "Registered customer " + saved.getName()
        );
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "CUSTOMER_CREATED"));
        return toDto(saved, null);
    }

    @Override
    @Transactional
    public CustomerDtos.CustomerDto updateCustomer(Long id, CustomerDtos.UpsertCustomerRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Customer customer = loadActiveCustomer(id, tenantId);
        String countryCode = normalizeCountryCode(request.phoneCountryCode(), request.phone());
        String phone = normalizePhoneNumber(request.phone(), countryCode);
        boolean phoneChanged = !phone.equals(customer.getPhone()) || !countryCode.equals(customer.getPhoneCountryCode());
        if (!phone.isEmpty() && phoneChanged
                && customerRepository.findByTenantIdAndPhoneCountryCodeAndPhoneAndDeletedAtIsNull(tenantId, countryCode, phone).isPresent()) {
            throw new BusinessRuleException(
                    HttpStatus.CONFLICT,
                    "DUPLICATE_CUSTOMER_PHONE",
                    "Phone already assigned to another customer: " + countryCode + " " + phone
            );
        }

        Map<String, Object> beforeSnap = snapshotOf(customer);
        applyFields(customer, request, countryCode, phone);
        customer.setUpdatedAt(Instant.now());
        Customer saved = customerRepository.saveAndFlush(customer);
        Map<String, Object> afterSnap = snapshotOf(saved);

        List<CustomerDtos.CustomerFieldDiffDto> diffs = computeFieldDiffs(beforeSnap, afterSnap);
        String summary = diffs.isEmpty()
                ? "Profile re-saved with no field modifications"
                : diffs.stream()
                        .map(d -> d.label() + ": " + d.oldValue() + " -> " + d.newValue())
                        .collect(java.util.stream.Collectors.joining("; "));

        recordRevision(tenantId, Objects.requireNonNull(saved.getId()), "UPDATED", beforeSnap, afterSnap, summary);
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.CUSTOMER_UPDATED,
                "Customer",
                String.valueOf(id),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Updated customer profile for " + saved.getName() + (diffs.isEmpty() ? "" : " (" + summary + ")"),
                beforeSnap,
                afterSnap
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "CUSTOMER_UPDATED"));

        Instant lastAt = loadLastActivityByCustomer(tenantId).get(id);
        return toDto(saved, lastAt);
    }

    @Override
    @Transactional
    public CustomerDtos.CustomerDto deleteCustomer(Long id, CustomerDtos.@Nullable DeleteCustomerRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Customer customer = loadActiveCustomer(id, tenantId);
        String reason = request != null && request.reason() != null ? request.reason().trim() : "";

        // Strict business rule: block deleting any customer while Khata receivable > 0
        if (customer.getCreditBalance().compareTo(BigDecimal.ZERO) > 0) {
            throw new BusinessRuleException(
                    HttpStatus.CONFLICT,
                    "CUSTOMER_HAS_OPEN_CREDIT",
                    "Cannot delete customer " + customer.getName() + " while "
                            + customer.getCreditBalance().setScale(2, RoundingMode.HALF_UP)
                            + " Khata balance is pending recovery. Settle or adjust balance first."
            );
        }

        String suppliedPassword = request != null && request.currentPassword() != null
                ? request.currentPassword()
                : "";
        String actor = SecurityUtils.currentUsername();
        UserAccount actorAccount = userAccountRepository.findByTenantIdAndUsernameIgnoreCase(tenantId, actor)
                .orElseThrow(() -> new BusinessRuleException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Operator account not found."));
        if (suppliedPassword.isBlank() || !passwordEncoder.matches(suppliedPassword, actorAccount.getPasswordHash())) {
            throw new BusinessRuleException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_PASSWORD",
                    "Current password verification failed. Customer deletion cancelled."
            );
        }

        Map<String, Object> beforeSnap = snapshotOf(customer);
        Instant now = Instant.now();
        Instant purgeAfter = now.plus(SOFT_DELETE_RETENTION_DAYS, ChronoUnit.DAYS);

        customer.setActive(false);
        customer.setDeletedAt(now);
        customer.setPurgeAfter(purgeAfter);
        customer.setDeletedByUsername(actor);
        customer.setDeletionReason(reason.isBlank() ? "Archived to 90-day Deleted Vault" : reason);
        customer.setUpdatedAt(now);
        Customer saved = customerRepository.saveAndFlush(customer);
        Map<String, Object> afterSnap = snapshotOf(saved);

        String summary = "Moved to 90-day Deleted Vault by @" + actor
                + (reason.isBlank() ? "" : " (" + reason + ")");
        recordRevision(tenantId, Objects.requireNonNull(saved.getId()), "SOFT_DELETED", beforeSnap, afterSnap, summary);
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.CUSTOMER_SOFT_DELETED,
                "Customer",
                String.valueOf(id),
                actor,
                SecurityUtils.currentTerminalCode(),
                "Soft-deleted customer " + saved.getName() + " (90-day vault; purge after " + purgeAfter + ")",
                beforeSnap,
                afterSnap
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "CUSTOMER_DELETED"));
        return toDto(saved, loadLastActivityByCustomer(tenantId).get(id));
    }

    @Override
    @Transactional
    public CustomerDtos.CustomerDto restoreCustomer(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Customer customer = loadCustomerIncludingDeleted(id, tenantId);
        if (customer.getDeletedAt() == null) {
            throw new BusinessRuleException("CUSTOMER_NOT_DELETED", "Customer " + customer.getName() + " is already active.");
        }
        String countryCode = customer.getPhoneCountryCode();
        String phone = customer.getPhone().trim();
        if (!phone.isEmpty()
                && customerRepository.findByTenantIdAndPhoneCountryCodeAndPhoneAndDeletedAtIsNull(tenantId, countryCode, phone).isPresent()) {
            throw new BusinessRuleException(
                    HttpStatus.CONFLICT,
                    "DUPLICATE_CUSTOMER_PHONE",
                    "Cannot restore because another active customer already uses phone " + countryCode + " " + phone
            );
        }

        Map<String, Object> beforeSnap = snapshotOf(customer);
        Instant now = Instant.now();
        String actor = SecurityUtils.currentUsername();
        customer.setDeletedAt(null);
        customer.setPurgeAfter(null);
        customer.setDeletedByUsername(null);
        customer.setDeletionReason(null);
        customer.setActive(true);
        customer.setUpdatedAt(now);
        Customer saved = customerRepository.saveAndFlush(customer);
        Map<String, Object> afterSnap = snapshotOf(saved);

        String summary = "Restored from 90-day recovery vault by @" + actor;
        recordRevision(tenantId, Objects.requireNonNull(saved.getId()), "RESTORED", beforeSnap, afterSnap, summary);
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.CUSTOMER_RESTORED,
                "Customer",
                String.valueOf(id),
                actor,
                SecurityUtils.currentTerminalCode(),
                "Restored customer " + saved.getName() + " from 90-day recovery vault",
                beforeSnap,
                afterSnap
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "CUSTOMER_RESTORED"));
        return toDto(saved, loadLastActivityByCustomer(tenantId).get(id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerDtos.CustomerRevisionDto> getCustomerHistory(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        loadCustomerIncludingDeleted(id, tenantId);
        return revisionRepository.findByTenantIdAndCustomerIdOrderByChangedAtDescIdDesc(tenantId, id)
                .stream()
                .map(rev -> {
                    Map<String, Object> prev = parseJsonMap(rev.getPreviousSnapshotJson());
                    Map<String, Object> next = rev.getNewSnapshotJson() != null ? parseJsonMap(rev.getNewSnapshotJson()) : null;
                    List<CustomerDtos.CustomerFieldDiffDto> diffs = next != null && "UPDATED".equals(rev.getActionType())
                            ? computeFieldDiffs(prev, next)
                            : List.of();
                    return new CustomerDtos.CustomerRevisionDto(
                            Objects.requireNonNull(rev.getId()),
                            rev.getCustomerId(),
                            rev.getActionType(),
                            rev.getChangedByUserId(),
                            rev.getChangedByUsername(),
                            prev,
                            next,
                            diffs,
                            rev.getChangeSummary(),
                            rev.getChangedAt()
                    );
                })
                .toList();
    }

    @Override
    @Scheduled(cron = "0 15 2 * * *")
    @Transactional
    public int purgeExpiredSoftDeletedCustomers() {
        // System cron spans all pharmacy tenants, bypassing Hibernate @TenantId session filtering.
        List<Map<String, Object>> expiredRows = jdbcTemplate.queryForList(
                """
                SELECT id, tenant_id
                FROM customers
                WHERE deleted_at IS NOT NULL
                  AND purge_after IS NOT NULL
                  AND purge_after < ?
                """,
                Timestamp.from(Instant.now())
        );
        if (expiredRows.isEmpty()) {
            return 0;
        }
        int purged = 0;
        for (Map<String, Object> row : expiredRows) {
            Object idObj = row.get("id");
            Object tidObj = row.get("tenant_id");
            if (!(idObj instanceof Number num) || tidObj == null) {
                continue;
            }
            long cid = num.longValue();
            UUID tid = tidObj instanceof UUID u ? u : UUID.fromString(tidObj.toString());
            jdbcTemplate.update(
                    "UPDATE sales_bills SET customer_id = NULL WHERE tenant_id = ? AND customer_id = ?",
                    tid, cid
            );
            jdbcTemplate.update(
                    "UPDATE sales_returns SET customer_id = NULL WHERE tenant_id = ? AND customer_id = ?",
                    tid, cid
            );
            jdbcTemplate.update(
                    "DELETE FROM customer_credit_payments WHERE tenant_id = ? AND customer_id = ?",
                    tid, cid
            );
            purged += jdbcTemplate.update(
                    "DELETE FROM customers WHERE tenant_id = ? AND id = ?",
                    tid, cid
            );
        }
        log.info("Purged {} soft-deleted customer record(s) past 90-day retention.", purged);
        return purged;
    }

    @Override
    @Transactional
    public @Nullable Long resolveOrCreateCustomer(
            @Nullable Long customerId,
            @Nullable String customerName,
            @Nullable String customerPhone
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        if (customerId != null) {
            return loadActiveCustomer(customerId, tenantId).getId();
        }
        String phone = customerPhone != null ? customerPhone.trim() : "";
        if (!phone.isEmpty()) {
            var existing = customerRepository.findByTenantIdAndPhoneAndDeletedAtIsNull(tenantId, phone);
            if (existing.isPresent()) {
                return existing.get().getId();
            }
            Customer created = new Customer();
            created.setTenantId(tenantId);
            created.setName(customerName != null && !customerName.isBlank() ? customerName.trim() : "Customer " + phone);
            created.setPhone(phone);
            created.setCreditLimit(DEFAULT_LIMIT);
            Instant now = Instant.now();
            created.setCreatedAt(now);
            created.setUpdatedAt(now);
            Customer saved = customerRepository.saveAndFlush(created);
            recordRevision(
                    tenantId,
                    Objects.requireNonNull(saved.getId()),
                    "CREATED",
                    Map.of(),
                    snapshotOf(saved),
                    "Auto-registered customer from POS bill"
            );
            return Objects.requireNonNull(saved.getId());
        }
        return null;
    }

    @Override
    @Transactional
    public void applyCreditSaleCharge(Long customerId, BigDecimal creditAmount) {
        applyCreditSaleCharge(customerId, creditAmount, null);
    }

    @Override
    @Transactional
    public void applyCreditSaleCharge(Long customerId, BigDecimal creditAmount, @Nullable String invoiceNumber) {
        if (creditAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        Customer customer = loadActiveCustomer(customerId, tenantId);
        BigDecimal currentUsed = customer.getCreditBalance().setScale(2, RoundingMode.HALF_UP);
        BigDecimal creditLimit = customer.getCreditLimit().setScale(2, RoundingMode.HALF_UP);
        BigDecimal available = creditLimit.subtract(currentUsed).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal nextBalance = currentUsed.add(creditAmount).setScale(2, RoundingMode.HALF_UP);
        if (nextBalance.compareTo(creditLimit) > 0) {
            throw new BusinessRuleException(
                    HttpStatus.CONFLICT,
                    "CREDIT_LIMIT_EXCEEDED",
                    "Credit debit (" + creditAmount + ") exceeds available credit for " + customer.getName()
                            + " — Credit Limit: " + creditLimit
                            + ", Credit Used: " + currentUsed
                            + ", Available Credit: " + available + "."
            );
        }
        customer.setCreditBalance(nextBalance);
        customer.setUpdatedAt(Instant.now());
        customerRepository.saveAndFlush(customer);

        TenantDtos.TerminalDto terminal = tenantService.resolveCurrentTerminal();
        CustomerCreditPayment debitEntry = new CustomerCreditPayment();
        debitEntry.setTenantId(tenantId);
        debitEntry.setCustomerId(customerId);
        debitEntry.setAmount(creditAmount.setScale(2, RoundingMode.HALF_UP));
        debitEntry.setPaymentMode("KHATA_DEBIT");
        debitEntry.setTransactionType("KHATA_DEBIT");
        debitEntry.setReferenceNo(invoiceNumber != null ? invoiceNumber.trim() : "");
        debitEntry.setNotes(invoiceNumber != null && !invoiceNumber.isBlank()
                ? "Unpaid balance debited from " + invoiceNumber.trim()
                : "POS Khata credit charge");
        debitEntry.setReceivedBy(SecurityUtils.currentUsername());
        debitEntry.setTerminalId(terminal.id());
        debitEntry.setTerminalCode(terminal.code());
        debitEntry.setTerminalDisplayName(terminal.displayName());
        debitEntry.setCreatedAt(Instant.now());
        paymentRepository.saveAndFlush(debitEntry);
    }

    @Override
    @Transactional
    public void applyCreditNoteRefund(Long customerId, BigDecimal refundCreditAmount) {
        if (refundCreditAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        Customer customer = loadActiveCustomer(customerId, tenantId);
        BigDecimal nextBalance = customer.getCreditBalance().subtract(refundCreditAmount).setScale(2, RoundingMode.HALF_UP);
        customer.setCreditBalance(nextBalance);
        customer.setUpdatedAt(Instant.now());
        customerRepository.saveAndFlush(customer);
    }

    @Override
    @Transactional
    public CustomerDtos.CustomerCreditPaymentDto recordCreditRepayment(
            Long customerId,
            CustomerDtos.RecordCreditRepaymentRequest request
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Customer customer = loadActiveCustomer(customerId, tenantId);

        List<CustomerDtos.CustomerPaymentSplitItem> splits = new ArrayList<>();
        if (request.paymentSplits() != null && !request.paymentSplits().isEmpty()) {
            for (CustomerDtos.CustomerPaymentSplitItem sp : request.paymentSplits()) {
                String mode = sp.paymentMode() != null ? sp.paymentMode().trim().toUpperCase(Locale.ROOT) : "";
                if (!REPAYMENT_MODES.contains(mode)) {
                    throw new BusinessRuleException("INVALID_PAYMENT_MODE",
                            "Unsupported Khata repayment mode: " + mode);
                }
                BigDecimal amt = sp.amount() != null ? sp.amount().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
                if (amt.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new BusinessRuleException("INVALID_REPAYMENT", "Each repayment split amount must be positive.");
                }
                splits.add(new CustomerDtos.CustomerPaymentSplitItem(
                        mode,
                        amt,
                        sp.referenceNo() != null ? sp.referenceNo().trim() : "",
                        sp.chequeDate(),
                        sp.notes() != null ? sp.notes().trim() : ""
                ));
            }
        } else {
            String mode = request.paymentMode() != null ? request.paymentMode().trim().toUpperCase(Locale.ROOT) : "";
            if (!REPAYMENT_MODES.contains(mode)) {
                throw new BusinessRuleException("INVALID_PAYMENT_MODE",
                        "Credit repayment mode must be CASH, QR_DIGITAL, CARD, BANK_TRANSFER, CHEQUE, UPI_ONLINE, or FONEPAY_QR.");
            }
            BigDecimal amt = request.amount() != null ? request.amount().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            if (amt.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleException("INVALID_REPAYMENT", "Repayment amount must be positive.");
            }
            splits.add(new CustomerDtos.CustomerPaymentSplitItem(
                    mode,
                    amt,
                    request.referenceNo() != null ? request.referenceNo().trim() : "",
                    null,
                    request.notes() != null ? request.notes().trim() : ""
            ));
        }

        BigDecimal totalAmt = splits.stream()
                .map(CustomerDtos.CustomerPaymentSplitItem::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        TenantDtos.TerminalDto terminal = tenantService.resolveCurrentTerminal();
        BigDecimal previousBalance = customer.getCreditBalance();
        BigDecimal updatedBalance = previousBalance.subtract(totalAmt).setScale(2, RoundingMode.HALF_UP);
        customer.setCreditBalance(updatedBalance);
        customer.setUpdatedAt(Instant.now());
        customerRepository.saveAndFlush(customer);

        UUID groupId = splits.size() > 1 ? UUID.randomUUID() : null;
        Instant now = Instant.now();
        String actor = SecurityUtils.currentUsername();
        List<CustomerDtos.CustomerCreditPaymentDto> savedDtos = new ArrayList<>(splits.size());
        for (int i = 0; i < splits.size(); i++) {
            CustomerDtos.CustomerPaymentSplitItem sp = splits.get(i);
            CustomerCreditPayment payment = new CustomerCreditPayment();
            payment.setTenantId(tenantId);
            payment.setCustomerId(customerId);
            payment.setAmount(sp.amount());
            payment.setPaymentMode(sp.paymentMode());
            payment.setReferenceNo(sp.referenceNo() != null ? sp.referenceNo() : "");
            String noteVal = sp.notes() != null && !sp.notes().isBlank()
                    ? sp.notes()
                    : (request.notes() != null ? request.notes().trim() : "");
            if (sp.chequeDate() != null) {
                noteVal = (noteVal.isBlank() ? "" : noteVal + " · ") + "Cheque date " + sp.chequeDate();
            }
            payment.setNotes(noteVal);
            payment.setReceivedBy(actor);
            payment.setTerminalId(terminal.id());
            payment.setTerminalCode(terminal.code());
            payment.setTerminalDisplayName(terminal.displayName());
            payment.setSettlementGroupId(groupId);
            payment.setChequeDate(sp.chequeDate());
            payment.setCreatedAt(now.plusMillis(i));
            CustomerCreditPayment saved = paymentRepository.saveAndFlush(payment);
            savedDtos.add(toPaymentDto(saved, customer.getName()));
        }

        CustomerDtos.CustomerCreditPaymentDto first = savedDtos.getFirst();
        CustomerDtos.CustomerCreditPaymentDto dto = savedDtos.size() > 1
                ? new CustomerDtos.CustomerCreditPaymentDto(
                        first.id(), first.customerId(), first.customerName(), totalAmt,
                        "MIXED_SPLIT", first.referenceNo(), first.notes(), first.receivedBy(),
                        first.terminalId(), first.terminalCode(), first.terminalDisplayName(),
                        first.createdAt(), first.transactionType(), groupId, null, savedDtos
                )
                : first;

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.CUSTOMER_CREDIT_REPAYMENT,
                "Customer",
                String.valueOf(customerId),
                actor,
                terminal.code(),
                "Recorded Khata repayment of " + totalAmt + " (" + dto.paymentMode() + ") from " + customer.getName(),
                Map.of("creditBalance", previousBalance),
                Map.of("creditBalance", updatedBalance, "paymentId", first.id(), "splitCount", splits.size())
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "KHATA_PAYMENT_SETTLED"));

        return dto;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerDtos.CustomerCreditPaymentDto> listRepayments(Long customerId) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Customer customer = loadCustomerIncludingDeleted(customerId, tenantId);
        return paymentRepository.findByTenantIdAndCustomerIdOrderByCreatedAtDesc(tenantId, customerId)
                .stream()
                .map(p -> toPaymentDto(p, customer.getName()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal sumCashRepaymentsForTerminalBetween(
            UUID tenantId,
            Long terminalId,
            String terminalCode,
            Instant start,
            Instant end
    ) {
        return paymentRepository.sumCashRepaymentsForTerminalBetween(tenantId, terminalId, terminalCode, start, end);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerDtos.RefillAlertDto> listRefillAlerts(int windowDays, int overdueDays) {
        UUID tenantId = SecurityUtils.currentTenantId();
        TenantDtos.StoreSettingsDto storeSettings = tenantService.getStoreSettings();
        int clampedWindow = Math.max(0, Math.min(windowDays, 30));
        int clampedOverdue = Math.max(0, Math.min(overdueDays, 30));
        LocalDate today = LocalDate.now();
        LocalDate fromDate = today.minusDays(clampedOverdue);
        LocalDate toDate = today.plusDays(clampedWindow);

        List<CustomerDtos.RefillAlertDto> alerts = new ArrayList<>();
        jdbcTemplate.query(
                """
                SELECT sbi.id AS bill_item_id,
                       sb.id AS bill_id,
                       COALESCE(sb.invoice_number, CONCAT('#', sb.id)) AS invoice_number,
                       COALESCE(sb.finalized_at, sb.created_at) AS sale_ts,
                       sb.customer_id,
                       COALESCE(NULLIF(c.name, ''), sb.customer_name) AS resolved_customer_name,
                       COALESCE(NULLIF(c.phone, ''), sb.customer_phone) AS resolved_customer_phone,
                       COALESCE(c.phone_country_code, '+977') AS resolved_country_code,
                       sbi.item_id,
                       sbi.item_brand_name,
                       sbi.quantity,
                       sbi.sell_unit_mode,
                       sbi.units_per_pack,
                       sbi.base_units_deducted,
                       sbi.course_days,
                       sbi.expected_refill_date,
                       sbi.last_reminded_at
                FROM sales_bill_items sbi
                JOIN sales_bills sb ON sb.id = sbi.bill_id AND sb.tenant_id = sbi.tenant_id
                LEFT JOIN customers c ON c.id = sb.customer_id AND c.tenant_id = sb.tenant_id
                WHERE sbi.tenant_id = ?
                  AND sb.status = 'FINALIZED'
                  AND sbi.expected_refill_date IS NOT NULL
                  AND sbi.expected_refill_date BETWEEN ? AND ?
                  AND (sb.customer_id IS NULL OR c.deleted_at IS NULL)
                  AND COALESCE(NULLIF(c.phone, ''), NULLIF(sb.customer_phone, '')) IS NOT NULL
                ORDER BY sbi.expected_refill_date ASC, sb.id DESC
                """,
                rs -> {
                    LocalDate refillDate = rs.getDate("expected_refill_date").toLocalDate();
                    long daysUntilDue = ChronoUnit.DAYS.between(today, refillDate);
                    Timestamp saleTs = rs.getTimestamp("sale_ts");
                    LocalDate saleDate = saleTs != null
                            ? saleTs.toInstant().atZone(ZoneOffset.UTC).toLocalDate()
                            : today;
                    Timestamp remindedTs = rs.getTimestamp("last_reminded_at");
                    Instant lastRemindedAt = remindedTs != null ? remindedTs.toInstant() : null;
                    boolean remindedToday = lastRemindedAt != null
                            && lastRemindedAt.atZone(java.time.ZoneId.systemDefault()).toLocalDate().equals(today);

                    long cidVal = rs.getLong("customer_id");
                    Long customerId = rs.wasNull() ? null : cidVal;
                    String customerName = rs.getString("resolved_customer_name");
                    String rawPhone = rs.getString("resolved_customer_phone");
                    String cc = rs.getString("resolved_country_code");
                    String customerPhone = buildFullDialPhone(cc, rawPhone);
                    String medName = rs.getString("item_brand_name");
                    int qty = rs.getInt("quantity");
                    String sellMode = rs.getString("sell_unit_mode");
                    String qtyDisplay = qty + ("PACK".equals(sellMode) ? " pack(s)" : " unit(s)");

                    String msg = buildRefillTemplateMessage(
                            customerName,
                            storeSettings.storeName(),
                            medName,
                            daysUntilDue,
                            refillDate
                    );
                    String waUrl = ManualWhatsappDeeplinkProvider.buildWhatsappUrl(
                            customerPhone,
                            storeSettings.phone(),
                            msg
                    );

                    alerts.add(new CustomerDtos.RefillAlertDto(
                            rs.getLong("bill_item_id"),
                            rs.getLong("bill_id"),
                            rs.getString("invoice_number"),
                            saleDate,
                            customerId,
                            customerName,
                            customerPhone,
                            rs.getLong("item_id"),
                            medName,
                            qtyDisplay,
                            rs.getInt("course_days"),
                            refillDate,
                            daysUntilDue,
                            lastRemindedAt,
                            remindedToday,
                            msg,
                            waUrl
                    ));
                },
                tenantId,
                Date.valueOf(fromDate),
                Date.valueOf(toDate)
        );
        return alerts;
    }

    @Override
    @Transactional
    public CustomerDtos.RefillReminderResultDto recordRefillReminder(
            Long billItemId,
            CustomerDtos.@Nullable RecordRefillReminderRequest request
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        TenantDtos.StoreSettingsDto storeSettings = tenantService.getStoreSettings();

        record LineRow(String customerName, String customerPhone, String medName, LocalDate expectedRefillDate) {}

        List<LineRow> found = jdbcTemplate.query(
                """
                SELECT COALESCE(NULLIF(c.name, ''), sb.customer_name) AS customer_name,
                       COALESCE(NULLIF(c.phone, ''), sb.customer_phone) AS customer_phone,
                       COALESCE(c.phone_country_code, '+977') AS country_code,
                       sbi.item_brand_name,
                       sbi.expected_refill_date
                FROM sales_bill_items sbi
                JOIN sales_bills sb ON sb.id = sbi.bill_id AND sb.tenant_id = sbi.tenant_id
                LEFT JOIN customers c ON c.id = sb.customer_id AND c.tenant_id = sb.tenant_id
                WHERE sbi.id = ? AND sbi.tenant_id = ?
                """,
                (rs, rowNum) -> {
                    Date d = rs.getDate("expected_refill_date");
                    return new LineRow(
                            rs.getString("customer_name"),
                            buildFullDialPhone(rs.getString("country_code"), rs.getString("customer_phone")),
                            rs.getString("item_brand_name"),
                            d != null ? d.toLocalDate() : LocalDate.now()
                    );
                },
                billItemId,
                tenantId
        );
        if (found.isEmpty()) {
            throw new NotFoundException("Dispensed bill item not found: " + billItemId);
        }

        LineRow line = found.getFirst();
        long daysUntilDue = ChronoUnit.DAYS.between(LocalDate.now(), line.expectedRefillDate());
        String finalMessage = request != null && request.messageText() != null && !request.messageText().isBlank()
                ? request.messageText().trim()
                : buildRefillTemplateMessage(
                        line.customerName(),
                        storeSettings.storeName(),
                        line.medName(),
                        daysUntilDue,
                        line.expectedRefillDate()
                );

        String requestedChannel = request != null && request.channel() != null && !request.channel().isBlank()
                ? request.channel().trim().toUpperCase(Locale.ROOT)
                : RefillNotificationProvider.RefillChannelType.MANUAL_WHATSAPP_DEEPLINK.name();

        RefillNotificationProvider provider = refillProviders.stream()
                .filter(p -> p.channelType().name().equals(requestedChannel))
                .findFirst()
                .orElseGet(() -> refillProviders.stream()
                        .filter(p -> p.channelType() == RefillNotificationProvider.RefillChannelType.MANUAL_WHATSAPP_DEEPLINK)
                        .findFirst()
                        .orElseThrow());

        RefillNotificationProvider.NotificationDispatchResult dispatch = provider.dispatchReminder(
                tenantId,
                storeSettings.autoRefillRemindersEnabled(),
                line.customerPhone(),
                storeSettings.phone(),
                finalMessage
        );

        Instant now = Instant.now();
        jdbcTemplate.update(
                "UPDATE sales_bill_items SET last_reminded_at = ? WHERE id = ? AND tenant_id = ?",
                Timestamp.from(now),
                billItemId,
                tenantId
        );

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.REFILL_REMINDER_LOGGED,
                "SalesBillItem",
                String.valueOf(billItemId),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Logged refill reminder via " + dispatch.channelCode() + " for " + line.customerName() + " (" + line.medName() + ")",
                null,
                Map.of("billItemId", billItemId, "channel", dispatch.channelCode(), "status", dispatch.status())
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "REFILL_REMINDER_LOGGED"));

        return new CustomerDtos.RefillReminderResultDto(
                billItemId,
                dispatch.channelCode(),
                dispatch.status(),
                now,
                dispatch.actionUrl(),
                finalMessage
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerDtos.RefillChannelDto> listRefillChannels() {
        UUID tenantId = SecurityUtils.currentTenantId();
        boolean autoEnabled = tenantService.getStoreSettings().autoRefillRemindersEnabled();
        return refillProviders.stream()
                .sorted(Comparator.comparing(p -> p.channelType().ordinal()))
                .map(p -> new CustomerDtos.RefillChannelDto(
                        p.channelType().name(),
                        p.displayName(),
                        p.isAvailable(tenantId, autoEnabled),
                        p.isAutomated(),
                        p.statusLabel(tenantId, autoEnabled),
                        p.description()
                ))
                .toList();
    }

    private String buildRefillTemplateMessage(
            String customerName,
            String storeName,
            String medicineList,
            long daysUntilDue,
            LocalDate refillDate
    ) {
        String resolvedCustomer = customerName.isBlank() ? "Valued Patient" : customerName;
        String durationPhrase = daysUntilDue > 0
                ? "will finish in " + daysUntilDue + " day(s) (on " + refillDate + ")"
                : (daysUntilDue == 0
                    ? "is finishing today (" + refillDate + ")"
                    : "finished " + Math.abs(daysUntilDue) + " day(s) ago (due " + refillDate + ")");
        return "Namaste " + resolvedCustomer + " ji, gentle reminder from " + storeName
                + ": your " + medicineList + " course " + durationPhrase
                + ". Please let us know if you would like us to keep your refill packed and ready for pickup or delivery. Thank you!";
    }

    private void recordRevision(
            UUID tenantId,
            Long customerId,
            String actionType,
            Map<String, Object> previousSnapshot,
            @Nullable Map<String, Object> newSnapshot,
            String summary
    ) {
        AuthenticatedUser actor = SecurityUtils.currentUser();
        CustomerRevisionHistory rev = new CustomerRevisionHistory();
        rev.setTenantId(tenantId);
        rev.setCustomerId(customerId);
        rev.setActionType(actionType);
        rev.setChangedByUserId(actor.id() > 0 ? actor.id() : null);
        rev.setChangedByUsername(actor.username());
        rev.setPreviousSnapshotJson(toJson(previousSnapshot));
        rev.setNewSnapshotJson(newSnapshot != null ? toJson(newSnapshot) : null);
        rev.setChangeSummary(summary);
        rev.setChangedAt(Instant.now());
        revisionRepository.save(rev);

        List<RevisionDtos.FieldDiffDto> diffs = (previousSnapshot.isEmpty() || newSnapshot == null)
                ? List.of()
                : computeFieldDiffs(previousSnapshot, newSnapshot).stream()
                        .map(d -> new RevisionDtos.FieldDiffDto(d.field(), d.label(), d.oldValue(), d.newValue()))
                        .toList();
        String entityLabel = newSnapshot != null && newSnapshot.get("name") != null
                ? String.valueOf(newSnapshot.get("name"))
                : String.valueOf(previousSnapshot.getOrDefault("name", "Customer #" + customerId));
        universalRevisionService.recordCustomerBridgeRevision(
                tenantId,
                customerId,
                entityLabel,
                actionType,
                previousSnapshot,
                newSnapshot,
                diffs,
                summary
        );
    }

    private Map<String, Object> snapshotOf(Customer c) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("name", c.getName());
        snap.put("phoneCountryCode", c.getPhoneCountryCode());
        snap.put("phone", c.getPhone());
        snap.put("idDocumentType", c.getIdDocumentType() != null ? c.getIdDocumentType() : "");
        snap.put("idDocumentNumber", c.getIdDocumentNumber() != null ? c.getIdDocumentNumber() : "");
        snap.put("address", c.getAddress());
        snap.put("creditLimit", c.getCreditLimit().setScale(2, RoundingMode.HALF_UP).toPlainString());
        snap.put("chronicNotes", c.getChronicNotes());
        snap.put("active", c.isActive());
        snap.put("deletedAt", c.getDeletedAt() != null ? c.getDeletedAt().toString() : "");
        return snap;
    }

    private List<CustomerDtos.CustomerFieldDiffDto> computeFieldDiffs(
            Map<String, Object> before,
            Map<String, Object> after
    ) {
        record FieldSpec(String key, String label) {}
        List<FieldSpec> tracked = List.of(
                new FieldSpec("name", "Name"),
                new FieldSpec("phoneCountryCode", "Country Code"),
                new FieldSpec("phone", "Phone"),
                new FieldSpec("idDocumentType", "ID Document Type"),
                new FieldSpec("idDocumentNumber", "ID Document Number"),
                new FieldSpec("address", "Address"),
                new FieldSpec("creditLimit", "Credit Limit"),
                new FieldSpec("chronicNotes", "Chronic Notes")
        );
        List<CustomerDtos.CustomerFieldDiffDto> diffs = new ArrayList<>();
        for (FieldSpec spec : tracked) {
            String oldVal = String.valueOf(before.getOrDefault(spec.key(), ""));
            String newVal = String.valueOf(after.getOrDefault(spec.key(), ""));
            if (!Objects.equals(oldVal, newVal)) {
                diffs.add(new CustomerDtos.CustomerFieldDiffDto(
                        spec.key(),
                        spec.label(),
                        oldVal.isEmpty() ? "—" : oldVal,
                        newVal.isEmpty() ? "—" : newVal
                ));
            }
        }
        return diffs;
    }

    private String toJson(Map<String, Object> map) {
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private Map<String, Object> parseJsonMap(@Nullable String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {});
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private Map<Long, Instant> loadLastActivityByCustomer(UUID tenantId) {
        Map<Long, Instant> map = new HashMap<>();
        jdbcTemplate.query(
                """
                SELECT customer_id, MAX(ts) AS last_ts FROM (
                    SELECT customer_id, created_at AS ts FROM sales_bills WHERE tenant_id = ? AND customer_id IS NOT NULL
                    UNION ALL
                    SELECT customer_id, created_at AS ts FROM customer_credit_payments WHERE tenant_id = ?
                ) activity GROUP BY customer_id
                """,
                rs -> {
                    Timestamp ts = rs.getTimestamp("last_ts");
                    if (ts != null) {
                        map.put(rs.getLong("customer_id"), ts.toInstant());
                    }
                },
                tenantId,
                tenantId
        );
        return map;
    }

    private static boolean matchesFilter(CustomerDtos.CustomerDto c, String filter) {
        return switch (filter) {
            case "DUE", "HAS_DUE" -> c.creditBalance().compareTo(BigDecimal.ZERO) > 0;
            case "NEAR_LIMIT", "OVER_LIMIT" -> c.creditLimit().compareTo(BigDecimal.ZERO) > 0
                    && c.creditBalance().divide(c.creditLimit(), 4, RoundingMode.HALF_UP)
                            .compareTo(NEAR_LIMIT_THRESHOLD) >= 0;
            case "CHRONIC" -> !c.chronicNotes().isBlank();
            default -> true;
        };
    }

    private Customer loadActiveCustomer(Long id, UUID tenantId) {
        return customerRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Active customer not found: " + id));
    }

    private Customer loadCustomerIncludingDeleted(Long id, UUID tenantId) {
        return customerRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Customer not found: " + id));
    }

    private void applyFields(
            Customer customer,
            CustomerDtos.UpsertCustomerRequest request,
            String countryCode,
            String phone
    ) {
        customer.setName(request.name().trim());
        customer.setPhoneCountryCode(countryCode);
        customer.setPhone(phone);
        customer.setAddress(request.address() != null ? request.address().trim() : "");
        if (request.creditLimit() != null) {
            customer.setCreditLimit(request.creditLimit().setScale(2, RoundingMode.HALF_UP));
        }
        customer.setChronicNotes(request.chronicNotes() != null ? request.chronicNotes().trim() : "");
        String docType = normalizeIdDocType(request.idDocumentType());
        String docNum = request.idDocumentNumber() != null ? request.idDocumentNumber().trim() : "";
        if (docType == null && !docNum.isEmpty()) {
            throw new BusinessRuleException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_KYC_DOCUMENT",
                    "Select an ID Document Type when entering an ID document number."
            );
        }
        customer.setIdDocumentType(docType);
        customer.setIdDocumentNumber(docType != null && !docNum.isEmpty() ? docNum : null);
    }

    private static String normalizeCountryCode(@Nullable String rawCode, @Nullable String rawPhone) {
        if (rawCode != null && !rawCode.isBlank()) {
            String trimmed = rawCode.trim().replaceAll("\\s+", "");
            if (trimmed.startsWith("00")) {
                trimmed = "+" + trimmed.substring(2);
            } else if (!trimmed.startsWith("+")) {
                trimmed = "+" + trimmed;
            }
            if (!trimmed.matches("^\\+[1-9][0-9]{0,3}$")) {
                throw new BusinessRuleException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_COUNTRY_CODE",
                        "Country code must be + followed by 1 to 4 digits (e.g. +977, +91, +1, +81)."
                );
            }
            return trimmed;
        }
        if (rawPhone != null) {
            String p = rawPhone.trim();
            if (p.startsWith("+")) {
                for (String known : new String[]{"+977", "+971", "+91", "+44", "+81", "+61", "+49", "+1"}) {
                    if (p.startsWith(known)) return known;
                }
            }
        }
        return "+977";
    }

    private static String normalizePhoneNumber(@Nullable String rawPhone, String countryCode) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return "";
        }
        String trimmed = rawPhone.trim();
        String ccDigits = countryCode.replace("+", "");
        if (trimmed.startsWith("+" + ccDigits)) {
            trimmed = trimmed.substring(ccDigits.length() + 1).replaceFirst("^[\\s\\-]+", "");
        }
        return trimmed;
    }

    private static String buildFullDialPhone(@Nullable String countryCode, @Nullable String phone) {
        String p = phone != null ? phone.trim() : "";
        if (p.isEmpty()) return "";
        if (p.startsWith("+")) return p;
        String cc = countryCode != null && !countryCode.isBlank() ? countryCode.trim() : "+977";
        return cc + " " + p;
    }

    private static @Nullable String normalizeIdDocType(@Nullable String rawDocType) {
        if (rawDocType == null || rawDocType.isBlank()) {
            return null;
        }
        String sanitized = rawDocType.replaceAll("[\\p{Cntrl}]", "").trim();
        if (sanitized.isEmpty() || "NONE".equalsIgnoreCase(sanitized)) {
            return null;
        }
        String upper = sanitized.toUpperCase(Locale.ROOT);
        if (VALID_ID_DOC_TYPES.contains(upper)) {
            return upper;
        }
        return sanitized.length() > 80 ? sanitized.substring(0, 80) : sanitized;
    }

    private CustomerDtos.CustomerDto toDto(Customer c, @Nullable Instant lastTransactionAt) {
        Long daysUntilPurge = null;
        if (c.getPurgeAfter() != null) {
            daysUntilPurge = Math.max(0L, ChronoUnit.DAYS.between(Instant.now(), c.getPurgeAfter()));
        }
        return new CustomerDtos.CustomerDto(
                Objects.requireNonNull(c.getId()),
                c.getName(),
                c.getPhone(),
                c.getAddress(),
                c.getCreditBalance(),
                c.getCreditLimit(),
                c.getChronicNotes(),
                c.isActive(),
                c.getCreatedAt(),
                c.getUpdatedAt(),
                lastTransactionAt,
                c.getDeletedAt(),
                c.getPurgeAfter(),
                c.getDeletedByUsername(),
                c.getDeletionReason(),
                daysUntilPurge,
                c.getPhoneCountryCode(),
                c.getIdDocumentType(),
                c.getIdDocumentNumber()
        );
    }

    private CustomerDtos.CustomerCreditPaymentDto toPaymentDto(CustomerCreditPayment p, String customerName) {
        return new CustomerDtos.CustomerCreditPaymentDto(
                Objects.requireNonNull(p.getId()),
                p.getCustomerId(),
                customerName,
                p.getAmount(),
                p.getPaymentMode(),
                p.getReferenceNo(),
                p.getNotes(),
                p.getReceivedBy(),
                p.getTerminalId(),
                p.getTerminalCode(),
                p.getTerminalDisplayName(),
                p.getCreatedAt(),
                p.getTransactionType(),
                p.getSettlementGroupId(),
                p.getChequeDate(),
                List.of()
        );
    }
}
