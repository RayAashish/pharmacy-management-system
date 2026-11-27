package com.raysi.pharmaflow.tenant.service;

import com.raysi.pharmaflow.tenant.model.StoreSettings;
import com.raysi.pharmaflow.tenant.repository.StoreSettingsRepository;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.model.Terminal;
import com.raysi.pharmaflow.tenant.repository.TerminalRepository;
import com.raysi.pharmaflow.tenant.model.UserAccount;
import com.raysi.pharmaflow.tenant.repository.UserAccountRepository;

import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class TenantServiceImpl implements TenantService {

    private final StoreSettingsRepository storeSettingsRepository;
    private final TerminalRepository terminalRepository;
    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;

    public TenantServiceImpl(
            StoreSettingsRepository storeSettingsRepository,
            TerminalRepository terminalRepository,
            UserAccountRepository userAccountRepository,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher
    ) {
        this.storeSettingsRepository = storeSettingsRepository;
        this.terminalRepository = terminalRepository;
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional(readOnly = true)
    public TenantDtos.PublicStoreProfileDto getPublicStoreProfile() {
        StoreSettings settings = loadSettings();
        return new TenantDtos.PublicStoreProfileDto(
                settings.getStoreName(),
                settings.getTagline(),
                settings.getLogoUrl(),
                settings.getCalendarMode(),
                settings.getCurrencySymbol()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public TenantDtos.StoreSettingsDto getStoreSettings() {
        return toDto(loadSettings());
    }

    @Override
    @Transactional
    public TenantDtos.StoreSettingsDto updateStoreSettings(TenantDtos.UpdateStoreSettingsRequest req) {
        StoreSettings settings = loadSettings();
        TenantDtos.StoreSettingsDto before = toDto(settings);

        settings.setStoreName(req.storeName().trim());
        settings.setLegalName(req.legalName().trim());
        settings.setTagline(req.tagline() != null ? req.tagline().trim() : "");
        settings.setLogoUrl(req.logoUrl().trim());
        settings.setLicenseNumber(req.licenseNumber().trim());
        settings.setTaxRegistrationNo(req.taxRegistrationNo().trim());
        settings.setAddress(req.address().trim());
        settings.setPhone(req.phone().trim());
        settings.setEmail(req.email() != null ? req.email().trim() : "");
        settings.setReceiptFooter(req.receiptFooter().trim());
        settings.setReceiptPaperSize(req.receiptPaperSize());
        settings.setCalendarMode(req.calendarMode());
        settings.setFiscalYearCode(req.fiscalYearCode().trim());
        settings.setCurrencySymbol(req.currencySymbol().trim());
        settings.setUpdatedAt(Instant.now());

        StoreSettings saved = storeSettingsRepository.save(settings);
        TenantDtos.StoreSettingsDto after = toDto(saved);

        eventPublisher.publishEvent(new AuditLogEvent(
                AuditLogEvent.AuditActionType.SETTINGS_UPDATED,
                "StoreSettings",
                String.valueOf(saved.getId()),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Updated white-label store settings for " + saved.getStoreName(),
                before,
                after
        ));

        return after;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TenantDtos.TerminalDto> listTerminals(boolean activeOnly) {
        List<Terminal> terminals = activeOnly
                ? terminalRepository.findByActiveTrueOrderByIdAsc()
                : terminalRepository.findAllByOrderByIdAsc();
        return terminals.stream().map(this::toTerminalDto).toList();
    }

    @Override
    @Transactional
    public TenantDtos.TerminalDto createTerminal(TenantDtos.CreateTerminalRequest request) {
        String code = request.code().trim();
        if (terminalRepository.existsByCodeIgnoreCase(code)) {
            throw new BusinessRuleException("DUPLICATE_TERMINAL", "Terminal code already exists: " + code);
        }
        Terminal saved = terminalRepository.save(new Terminal(code, request.name().trim(), request.terminalType()));
        return toTerminalDto(saved);
    }

    @Override
    @Transactional
    public TenantDtos.TerminalDto toggleTerminal(Long id) {
        Terminal terminal = terminalRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Terminal not found: " + id));
        terminal.setActive(!terminal.isActive());
        return toTerminalDto(terminalRepository.save(terminal));
    }

    @Override
    @Transactional
    public void touchTerminalHeartbeat(String terminalCode) {
        terminalRepository.findByCodeIgnoreCase(terminalCode.trim()).ifPresent(terminal -> {
            terminal.setLastSeenAt(Instant.now());
            terminalRepository.save(terminal);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<TenantDtos.UserAccountDto> listUsers() {
        return userAccountRepository.findAllByOrderByIdAsc().stream()
                .map(this::toUserDto)
                .toList();
    }

    @Override
    @Transactional
    public TenantDtos.UserAccountDto createUser(TenantDtos.CreateUserRequest request) {
        String username = request.username().trim().toLowerCase();
        if (userAccountRepository.existsByUsernameIgnoreCase(username)) {
            throw new BusinessRuleException("DUPLICATE_USER", "Username already exists: " + username);
        }
        String passwordHash = passwordEncoder.encode(request.password());
        String pinHash = request.pin() != null && !request.pin().isBlank()
                ? passwordEncoder.encode(request.pin().trim())
                : null;
        UserAccount created = userAccountRepository.save(
                new UserAccount(username, request.fullName().trim(), passwordHash, pinHash, request.role())
        );
        return toUserDto(created);
    }

    @Override
    @Transactional
    public TenantDtos.UserAccountDto updateUser(Long id, TenantDtos.UpdateUserRequest request) {
        UserAccount user = userAccountRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("User not found: " + id));
        if ("admin".equalsIgnoreCase(user.getUsername()) && !request.active()) {
            throw new BusinessRuleException("PROTECTED_ADMIN", "Primary admin account cannot be deactivated");
        }
        user.setFullName(request.fullName().trim());
        user.setRole(request.role());
        user.setActive(request.active());
        if (request.password() != null && !request.password().isBlank()) {
            user.setPasswordHash(passwordEncoder.encode(request.password()));
        }
        if (request.pin() != null && !request.pin().isBlank()) {
            user.setPinHash(passwordEncoder.encode(request.pin().trim()));
        }
        user.setUpdatedAt(Instant.now());
        return toUserDto(userAccountRepository.save(user));
    }

    private StoreSettings loadSettings() {
        return storeSettingsRepository.findById(1L)
                .orElseThrow(() -> new NotFoundException("Store settings not initialized"));
    }

    private TenantDtos.StoreSettingsDto toDto(StoreSettings s) {
        return new TenantDtos.StoreSettingsDto(
                s.getId(),
                s.getStoreName(),
                s.getLegalName(),
                s.getTagline(),
                s.getLogoUrl(),
                s.getLicenseNumber(),
                s.getTaxRegistrationNo(),
                s.getAddress(),
                s.getPhone(),
                s.getEmail(),
                s.getReceiptFooter(),
                s.getReceiptPaperSize(),
                s.getCalendarMode(),
                s.getFiscalYearCode(),
                s.getCurrencySymbol(),
                s.getUpdatedAt()
        );
    }

    private TenantDtos.TerminalDto toTerminalDto(Terminal t) {
        return new TenantDtos.TerminalDto(
                t.getId() != null ? t.getId() : 0L,
                t.getCode(),
                t.getName(),
                t.getTerminalType(),
                t.isActive(),
                t.getLastSeenAt()
        );
    }

    private TenantDtos.UserAccountDto toUserDto(UserAccount u) {
        return new TenantDtos.UserAccountDto(
                u.getId() != null ? u.getId() : 0L,
                u.getUsername(),
                u.getFullName(),
                u.getRole(),
                u.isActive(),
                u.getPinHash() != null && !u.getPinHash().isBlank(),
                u.getCreatedAt()
        );
    }
}
