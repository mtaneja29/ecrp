package io.github.mtaneja29.ecrp.dto;

import java.util.List;

/**
 * Everything an agent sees about one customer.
 *
 * @param history newest first
 */
public record CustomerReview(
        CustomerDetails customer,
        PredictionDetails prediction,
        List<String> reasons,
        List<HistoryEntry> history) {
}
