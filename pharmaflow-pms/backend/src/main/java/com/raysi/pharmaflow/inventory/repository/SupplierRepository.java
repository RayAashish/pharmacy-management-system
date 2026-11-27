package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.Supplier;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {
    boolean existsByNameIgnoreCase(String name);
    List<Supplier> findAllByOrderByNameAsc();
}
