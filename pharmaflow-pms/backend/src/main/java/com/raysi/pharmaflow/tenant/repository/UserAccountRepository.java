package com.raysi.pharmaflow.tenant.repository;

import com.raysi.pharmaflow.tenant.model.UserAccount;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {
    Optional<UserAccount> findByUsernameIgnoreCase(String username);
    boolean existsByUsernameIgnoreCase(String username);
    List<UserAccount> findAllByOrderByIdAsc();
}
