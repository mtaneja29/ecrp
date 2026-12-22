package io.github.mtaneja29.ecrp.dao;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import io.github.mtaneja29.ecrp.entity.PredictionResult;

public interface PredictionResultRepository extends JpaRepository<PredictionResult, Long> {

    // Spring Data derives the SQL from the method name - no query written
    Page<PredictionResult> findByRiskBand(String riskBand, Pageable pageable);

    long countByRiskBand(String riskBand);

    long countByRiskBandAndActionStatus(String riskBand, String actionStatus);

    Optional<PredictionResult> findByCustomerId(Long customerId);

    // changes the status only, so it can't write back an old score while a scan is running
    @Modifying
    @Query("update PredictionResult p set p.actionStatus = 'UNFLAGGED' where p.customerId = ?1")
    int markUnflagged(Long customerId);
}
