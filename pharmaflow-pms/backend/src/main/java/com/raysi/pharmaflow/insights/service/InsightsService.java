package com.raysi.pharmaflow.insights.service;

import com.raysi.pharmaflow.insights.dto.InsightsDtos;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;

public interface InsightsService {

    InsightsDtos.InsightsOverviewDto getOverview(
            @Nullable String preset,
            @Nullable LocalDate fromDate,
            @Nullable LocalDate toDate
    );
}
