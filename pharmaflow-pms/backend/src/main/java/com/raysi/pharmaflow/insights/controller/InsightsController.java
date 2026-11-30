package com.raysi.pharmaflow.insights.controller;

import com.raysi.pharmaflow.insights.dto.InsightsDtos;
import com.raysi.pharmaflow.insights.service.InsightsService;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/insights")
@PreAuthorize("hasRole('ADMIN')")
public class InsightsController {

    private final InsightsService insightsService;

    public InsightsController(InsightsService insightsService) {
        this.insightsService = insightsService;
    }

    @GetMapping("/overview")
    public InsightsDtos.InsightsOverviewDto getOverview(
            @RequestParam(defaultValue = "30D") String preset,
            @RequestParam(required = false) @Nullable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @Nullable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return insightsService.getOverview(preset, from, to);
    }
}
