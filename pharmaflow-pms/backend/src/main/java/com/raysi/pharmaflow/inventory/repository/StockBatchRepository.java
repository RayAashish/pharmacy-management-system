package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.StockBatch;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface StockBatchRepository extends JpaRepository<StockBatch, Long> {

    List<StockBatch> findByItemIdOrderByExpiryDateAscIdAsc(Long itemId);

    List<StockBatch> findByItemIdInOrderByExpiryDateAscIdAsc(Collection<Long> itemIds);

    List<StockBatch> findAllByOrderByExpiryDateAscIdAsc();

    Optional<StockBatch> findByItemIdAndBatchNumberIgnoreCase(Long itemId, String batchNumber);
}
