package io.github.mtaneja29.ecrp.dto;

import java.time.LocalDateTime;

import io.github.mtaneja29.ecrp.entity.ActionStatus;
import io.github.mtaneja29.ecrp.entity.PredictionResult;
import io.github.mtaneja29.ecrp.entity.RiskBand;

/** A customer's score and what an agent did about it. */
public record PredictionDetails(
        Double churnProbability,
        RiskBand riskBand,
        LocalDateTime assessedAt,
        ActionStatus actionStatus) {

    public static PredictionDetails from(PredictionResult prediction) {
        return new PredictionDetails(
                prediction.getChurnProbability(),
                prediction.getRiskBand(),
                prediction.getAssessedAt(),
                prediction.getActionStatus());
    }
}
