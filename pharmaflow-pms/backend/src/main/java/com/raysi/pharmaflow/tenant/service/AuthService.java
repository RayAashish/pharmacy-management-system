package com.raysi.pharmaflow.tenant.service;

import com.raysi.pharmaflow.tenant.security.JwtService;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.model.Terminal;
import com.raysi.pharmaflow.tenant.repository.TerminalRepository;
import com.raysi.pharmaflow.tenant.model.UserAccount;
import com.raysi.pharmaflow.tenant.repository.UserAccountRepository;

import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.security.AuthenticatedUser;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AuthService {

    private final UserAccountRepository userAccountRepository;
    private final TerminalRepository terminalRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TenantService tenantService;

    public AuthService(
            UserAccountRepository userAccountRepository,
            TerminalRepository terminalRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            TenantService tenantService
    ) {
        this.userAccountRepository = userAccountRepository;
        this.terminalRepository = terminalRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.tenantService = tenantService;
    }

    @Transactional
    public TenantDtos.LoginResponse login(TenantDtos.LoginRequest request) {
        UserAccount user = userAccountRepository.findByUsernameIgnoreCase(request.username().trim())
                .orElseThrow(() -> new BadCredentialsException("Invalid username or credentials"));

        if (!user.isActive()) {
            throw new BusinessRuleException("ACCOUNT_DISABLED", "User account is deactivated");
        }

        boolean authenticated = false;
        if (request.password() != null && !request.password().isBlank()) {
            authenticated = passwordEncoder.matches(request.password(), user.getPasswordHash());
        } else if (request.pin() != null && !request.pin().isBlank() && user.getPinHash() != null) {
            authenticated = passwordEncoder.matches(request.pin().trim(), user.getPinHash());
        }

        if (!authenticated) {
            throw new BadCredentialsException("Invalid username, password, or PIN");
        }

        String terminalCode = request.terminalCode() != null && !request.terminalCode().isBlank()
                ? request.terminalCode().trim()
                : "Counter-1";

        Terminal terminal = terminalRepository.findByCodeIgnoreCase(terminalCode)
                .filter(Terminal::isActive)
                .orElseThrow(() -> new BusinessRuleException("INVALID_TERMINAL", "Active terminal not found: " + terminalCode));
        terminal.setLastSeenAt(Instant.now());
        terminalRepository.save(terminal);

        Long userId = user.getId() != null ? user.getId() : 0L;
        AuthenticatedUser principal = new AuthenticatedUser(
                userId,
                user.getUsername(),
                user.getFullName(),
                user.getRole().name(),
                terminal.getCode()
        );
        JwtService.IssuedToken issued = jwtService.issueToken(principal);

        TenantDtos.UserAccountDto userDto = new TenantDtos.UserAccountDto(
                userId,
                user.getUsername(),
                user.getFullName(),
                user.getRole(),
                user.isActive(),
                user.getPinHash() != null && !user.getPinHash().isBlank(),
                user.getCreatedAt()
        );

        return new TenantDtos.LoginResponse(
                issued.token(),
                issued.expiresAt(),
                userDto,
                terminal.getCode(),
                tenantService.getStoreSettings()
        );
    }
}
