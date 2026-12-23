package io.github.mtaneja29.ecrp.dto;

import io.github.mtaneja29.ecrp.entity.ActionStatus;
import io.github.mtaneja29.ecrp.entity.Customer;
import io.github.mtaneja29.ecrp.entity.PredictionResult;
import io.github.mtaneja29.ecrp.entity.RiskBand;

/** One line of the dashboard table. */
public record RiskRow(
        Long customerId,
        String externalId,
        String contract,
        Integer tenure,
        Double monthlyCharges,
        Double churnProbability,
        RiskBand riskBand,
        ActionStatus actionStatus) {

    public static RiskRow from(Customer customer, PredictionResult prediction) {
        return new RiskRow(
                customer.getId(),
                customer.getExternalId(),
                customer.getContract(),
                customer.getTenure(),
                customer.getMonthlyCharges(),
                prediction.getChurnProbability(),
                prediction.getRiskBand(),
                prediction.getActionStatus());
    }
}
