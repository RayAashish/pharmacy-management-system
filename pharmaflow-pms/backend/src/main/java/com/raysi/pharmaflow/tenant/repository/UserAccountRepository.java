package com.raysi.pharmaflow.tenant.repository;

import com.raysi.pharmaflow.tenant.model.UserAccount;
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
    long countByTenantId(UUID tenantId);

    @Query(value = "SELECT DISTINCT LOWER(username) FROM users", nativeQuery = true)
    List<String> findAllNormalizedUsernames();

    @Query(value = "SELECT EXISTS (SELECT 1 FROM users WHERE LOWER(username) = LOWER(:username))", nativeQuery = true)
    boolean existsGloballyByUsernameIgnoreCase(@Param("username") String username);
}
