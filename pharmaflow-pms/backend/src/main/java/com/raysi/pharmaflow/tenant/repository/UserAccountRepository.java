package com.raysi.pharmaflow.tenant.repository;

import com.raysi.pharmaflow.tenant.model.UserAccount;
import com.raysi.pharmaflow.tenant.model.UserRole;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {
    Optional<UserAccount> findByTenantIdAndUsernameIgnoreCase(UUID tenantId, String username);
    Optional<UserAccount> findByIdAndTenantId(Long id, UUID tenantId);
    boolean existsByTenantIdAndUsernameIgnoreCase(UUID tenantId, String username);
    boolean existsByEmailIgnoreCase(String email);
    List<UserAccount> findByTenantIdOrderByIdAsc(UUID tenantId);
    List<UserAccount> findByUsernameIgnoreCaseOrEmailIgnoreCase(String username, String email);
    Optional<UserAccount> findFirstByTenantIdAndRoleAndActiveTrueOrderByIdAsc(UUID tenantId, UserRole role);
    List<UserAccount> findByRoleAndActiveTrue(UserRole role);
    long countByTenantId(UUID tenantId);
    long countByTenantIdAndActiveTrue(UUID tenantId);

    @Query("SELECT u.tokenVersion FROM UserAccount u JOIN Tenant t ON u.tenantId = t.id WHERE u.id = :id AND u.active = true AND t.status = 'ACTIVE'")
    @Nullable Integer findActiveSessionTokenVersion(@Param("id") Long id);

    @Query(value = "SELECT DISTINCT LOWER(username) FROM users", nativeQuery = true)
    List<String> findAllNormalizedUsernames();

    @Query(value = "SELECT EXISTS (SELECT 1 FROM users WHERE LOWER(username) = LOWER(:username))", nativeQuery = true)
    boolean existsGloballyByUsernameIgnoreCase(@Param("username") String username);
}
