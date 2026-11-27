package com.raysi.pharmaflow.backup.repository;

import com.raysi.pharmaflow.backup.model.BackupHistory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BackupHistoryRepository extends JpaRepository<BackupHistory, Long> {
    List<BackupHistory> findTop30ByOrderByCreatedAtDesc();
}
