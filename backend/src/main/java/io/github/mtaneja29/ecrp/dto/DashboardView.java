package io.github.mtaneja29.ecrp.dto;

import java.util.List;

/** The summary counts and one page of scored customers. */
public record DashboardView(
        DashboardCounts counts,
        BandFilter band,
        int page,
        int totalPages,
        List<RiskRow> rows) {
}
