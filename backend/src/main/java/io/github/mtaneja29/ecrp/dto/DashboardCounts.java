package io.github.mtaneja29.ecrp.dto;

/**
 * The numbers on the cards at the top of the dashboard.
 *
 * @param totalCustomers every uploaded customer, scored or not
 * @param all            every scored customer: high, medium and low added up
 */
public record DashboardCounts(
        long totalCustomers,
        BandCount all,
        BandCount high,
        BandCount medium,
        BandCount low) {
}
