package com.raysi.pharmaflow.common.web;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;

    public HealthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        try {
            Integer dbCheck = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            boolean dbUp = dbCheck != null && dbCheck == 1;
            return ResponseEntity.ok(Map.of(
                    "status", dbUp ? "UP" : "DEGRADED",
                    "database", dbUp ? "UP" : "DOWN",
                    "virtualThread", Thread.currentThread().isVirtual(),
                    "timestamp", Instant.now().toString()
            ));
        } catch (Exception ex) {
            return ResponseEntity.status(503).body(Map.of(
                    "status", "DOWN",
                    "database", "DOWN",
                    "error", ex.getMessage() != null ? ex.getMessage() : "Database unavailable",
                    "timestamp", Instant.now().toString()
            ));
        }
    }
}
