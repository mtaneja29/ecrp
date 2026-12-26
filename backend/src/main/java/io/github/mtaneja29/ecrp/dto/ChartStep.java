package io.github.mtaneja29.ecrp.dto;

import java.math.BigDecimal;

/**
 * One bar of the dashboard chart: the pending customers at one percent of churn risk.
 *
 * @param percent       the churn risk, rounded down: 53 means 53% up to 54%. 99 includes 100%
 * @param pending       how many customers
 * @param revenueAtRisk what they pay per month, each multiplied by their churn probability
 */
public record ChartStep(long percent, long pending, BigDecimal revenueAtRisk) {
}
