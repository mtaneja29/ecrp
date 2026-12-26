package io.github.mtaneja29.ecrp.dto;

import java.util.List;

/**
 * The summary counts and one page of scored customers.
 *
 * @param totalRows customers on all pages together, after the band and the search
 */
public record DashboardView(
        DashboardCounts counts,
        BandFilter band,
        int page,
        int totalPages,
        long totalRows,
        List<RiskRow> rows) {
}
