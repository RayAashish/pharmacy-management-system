package com.raysi.pharmaflow.tenant.repository;

import com.raysi.pharmaflow.tenant.model.Terminal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TerminalRepository extends JpaRepository<Terminal, Long> {
    Optional<Terminal> findByCodeIgnoreCase(String code);
    boolean existsByCodeIgnoreCase(String code);
    List<Terminal> findAllByOrderByIdAsc();
    List<Terminal> findByActiveTrueOrderByIdAsc();
}
