package com.raysi.pharmaflow.tenant.repository;

import com.raysi.pharmaflow.tenant.model.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {
    Optional<UserAccount> findByTenantIdAndUsernameIgnoreCase(UUID tenantId, String username);
    Optional<UserAccount> findByIdAndTenantId(Long id, UUID tenantId);
    boolean existsByTenantIdAndUsernameIgnoreCase(UUID tenantId, String username);
    List<UserAccount> findByTenantIdOrderByIdAsc(UUID tenantId);
    List<UserAccount> findByUsernameIgnoreCaseOrEmailIgnoreCase(String username, String email);
    long countByTenantId(UUID tenantId);
}
