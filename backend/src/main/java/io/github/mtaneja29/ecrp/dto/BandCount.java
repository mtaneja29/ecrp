package io.github.mtaneja29.ecrp.dto;

import java.math.BigDecimal;

/**
 * The numbers of one risk band.
 *
 * @param total         customers in the band
 * @param pending       how many of them no agent has dealt with yet
 * @param revenueAtRisk what the pending customers pay per month, each multiplied by their churn probability
 */
public record BandCount(long total, long pending, BigDecimal revenueAtRisk) {
}
