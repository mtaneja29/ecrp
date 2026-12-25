package io.github.mtaneja29.ecrp.dao;

import java.math.BigDecimal;

import io.github.mtaneja29.ecrp.entity.RiskBand;

/** One row of PredictionResultRepository.addUpBands(). Each getter reads the column of the same name. */
public interface BandTotals {

    RiskBand getRiskBand();

    long getTotal();

    long getPending();

    BigDecimal getRevenueAtRisk();
}
