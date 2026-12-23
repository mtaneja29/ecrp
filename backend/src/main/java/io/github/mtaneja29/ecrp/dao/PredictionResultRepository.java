package io.github.mtaneja29.ecrp.dao;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import io.github.mtaneja29.ecrp.entity.ActionStatus;
import io.github.mtaneja29.ecrp.entity.PredictionResult;
import io.github.mtaneja29.ecrp.entity.RiskBand;

public interface PredictionResultRepository extends JpaRepository<PredictionResult, Long> {

    Page<PredictionResult> findByRiskBand(RiskBand riskBand, Pageable pageable);

    long countByRiskBand(RiskBand riskBand);

    long countByRiskBandAndActionStatus(RiskBand riskBand, ActionStatus actionStatus);

    Optional<PredictionResult> findByCustomerId(Long customerId);

    // changes the status only, so it can't write back an old score while a scan is running
    @Modifying
    @Query("update PredictionResult p set p.actionStatus = ActionStatus.UNFLAGGED where p.customerId = ?1")
    int markUnflagged(Long customerId);
}
