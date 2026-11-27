package com.raysi.pharmaflow.customer.service;

import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.customer.dto.CustomerDtos;
import com.raysi.pharmaflow.customer.model.Customer;
import com.raysi.pharmaflow.customer.model.CustomerCreditPayment;
import com.raysi.pharmaflow.customer.repository.CustomerCreditPaymentRepository;
import com.raysi.pharmaflow.customer.repository.CustomerRepository;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantService;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class CustomerServiceImpl implements CustomerService {

    private static final BigDecimal DEFAULT_LIMIT = new BigDecimal("5000.00");
    private static final Set<String> REPAYMENT_MODES = Set.of("CASH", "QR_DIGITAL", "CARD");

    private final CustomerRepository customerRepository;
    private final CustomerCreditPaymentRepository paymentRepository;
    private final TenantService tenantService;
    private final ApplicationEventPublisher eventPublisher;

    public CustomerServiceImpl(
            CustomerRepository customerRepository,
            CustomerCreditPaymentRepository paymentRepository,
            TenantService tenantService,
            ApplicationEventPublisher eventPublisher
    ) {
        this.customerRepository = customerRepository;
        this.paymentRepository = paymentRepository;
        this.tenantService = tenantService;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerDtos.CustomerDto> listCustomers(@Nullable String q) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String query = q != null ? q.trim() : "";
        return customerRepository.searchCustomers(tenantId, query).stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerDtos.CustomerDto getCustomer(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        return toDto(loadCustomer(id, tenantId));
    }

    @Override
    @Transactional
    public CustomerDtos.CustomerDto createCustomer(CustomerDtos.UpsertCustomerRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String phone = request.phone() != null ? request.phone().trim() : "";
        if (!phone.isEmpty() && customerRepository.findByTenantIdAndPhone(tenantId, phone).isPresent()) {
            throw new BusinessRuleException("DUPLICATE_CUSTOMER_PHONE", "Customer already registered with phone: " + phone);
        }
        Customer customer = new Customer();
        customer.setTenantId(tenantId);
        applyFields(customer, request, phone);
        Instant now = Instant.now();
        customer.setCreatedAt(now);
        customer.setUpdatedAt(now);
        return toDto(customerRepository.saveAndFlush(customer));
    }

    @Override
    @Transactional
    public CustomerDtos.CustomerDto updateCustomer(Long id, CustomerDtos.UpsertCustomerRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Customer customer = loadCustomer(id, tenantId);
        String phone = request.phone() != null ? request.phone().trim() : "";
        if (!phone.isEmpty() && !phone.equals(customer.getPhone())
                && customerRepository.findByTenantIdAndPhone(tenantId, phone).isPresent()) {
            throw new BusinessRuleException("DUPLICATE_CUSTOMER_PHONE", "Phone already assigned to another customer: " + phone);
        }
        applyFields(customer, request, phone);
        customer.setUpdatedAt(Instant.now());
        return toDto(customerRepository.saveAndFlush(customer));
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
            return loadCustomer(customerId, tenantId).getId();
        }
        String phone = customerPhone != null ? customerPhone.trim() : "";
        if (!phone.isEmpty()) {
            var existing = customerRepository.findByTenantIdAndPhone(tenantId, phone);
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
            return Objects.requireNonNull(customerRepository.saveAndFlush(created).getId());
        }
        return null;
    }

    @Override
    @Transactional
    public void applyCreditSaleCharge(Long customerId, BigDecimal creditAmount) {
        if (creditAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        Customer customer = loadCustomer(customerId, tenantId);
        BigDecimal nextBalance = customer.getCreditBalance().add(creditAmount).setScale(2, RoundingMode.HALF_UP);
        if (nextBalance.compareTo(customer.getCreditLimit()) > 0) {
            throw new BusinessRuleException(
                    "CREDIT_LIMIT_EXCEEDED",
                    "Credit sale (" + creditAmount + ") exceeds limit for " + customer.getName()
                            + " (current balance: " + customer.getCreditBalance()
                            + ", limit: " + customer.getCreditLimit() + ")."
            );
        }
        customer.setCreditBalance(nextBalance);
        customer.setUpdatedAt(Instant.now());
        customerRepository.saveAndFlush(customer);
    }

    @Override
    @Transactional
    public void applyCreditNoteRefund(Long customerId, BigDecimal refundCreditAmount) {
        if (refundCreditAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        Customer customer = loadCustomer(customerId, tenantId);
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
        Customer customer = loadCustomer(customerId, tenantId);
        String mode = request.paymentMode().trim().toUpperCase(Locale.ROOT);
        if (!REPAYMENT_MODES.contains(mode)) {
            throw new BusinessRuleException("INVALID_PAYMENT_MODE", "Credit repayment mode must be CASH, QR_DIGITAL, or CARD.");
        }
        BigDecimal amt = request.amount().setScale(2, RoundingMode.HALF_UP);
        if (amt.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("INVALID_REPAYMENT", "Repayment amount must be positive.");
        }

        TenantDtos.TerminalDto terminal = tenantService.resolveCurrentTerminal();
        BigDecimal previousBalance = customer.getCreditBalance();
        BigDecimal updatedBalance = previousBalance.subtract(amt).setScale(2, RoundingMode.HALF_UP);
        customer.setCreditBalance(updatedBalance);
        customer.setUpdatedAt(Instant.now());
        customerRepository.saveAndFlush(customer);

        CustomerCreditPayment payment = new CustomerCreditPayment();
        payment.setTenantId(tenantId);
        payment.setCustomerId(customerId);
        payment.setAmount(amt);
        payment.setPaymentMode(mode);
        payment.setReferenceNo(request.referenceNo() != null ? request.referenceNo().trim() : "");
        payment.setNotes(request.notes() != null ? request.notes().trim() : "");
        payment.setReceivedBy(SecurityUtils.currentUsername());
        payment.setTerminalId(terminal.id());
        payment.setTerminalCode(terminal.code());
        payment.setTerminalDisplayName(terminal.displayName());
        payment.setCreatedAt(Instant.now());

        CustomerCreditPayment saved = paymentRepository.saveAndFlush(payment);
        CustomerDtos.CustomerCreditPaymentDto dto = toPaymentDto(saved, customer.getName());

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.CUSTOMER_CREDIT_REPAYMENT,
                "Customer",
                String.valueOf(customerId),
                SecurityUtils.currentUsername(),
                terminal.code(),
                "Recorded Khata repayment of " + amt + " (" + mode + ") from " + customer.getName(),
                java.util.Map.of("creditBalance", previousBalance),
                java.util.Map.of("creditBalance", updatedBalance, "paymentId", Objects.requireNonNull(saved.getId()))
        ));

        return dto;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerDtos.CustomerCreditPaymentDto> listRepayments(Long customerId) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Customer customer = loadCustomer(customerId, tenantId);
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

    private Customer loadCustomer(Long id, UUID tenantId) {
        return customerRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Customer not found: " + id));
    }

    private void applyFields(Customer customer, CustomerDtos.UpsertCustomerRequest request, String phone) {
        customer.setName(request.name().trim());
        customer.setPhone(phone);
        customer.setAddress(request.address() != null ? request.address().trim() : "");
        if (request.creditLimit() != null) {
            customer.setCreditLimit(request.creditLimit().setScale(2, RoundingMode.HALF_UP));
        }
        customer.setChronicNotes(request.chronicNotes() != null ? request.chronicNotes().trim() : "");
    }

    private CustomerDtos.CustomerDto toDto(Customer c) {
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
                c.getUpdatedAt()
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
                p.getCreatedAt()
        );
    }
}
