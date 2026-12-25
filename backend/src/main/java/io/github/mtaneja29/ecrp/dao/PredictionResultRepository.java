package io.github.mtaneja29.ecrp.dao;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import io.github.mtaneja29.ecrp.entity.PredictionResult;
import io.github.mtaneja29.ecrp.entity.RiskBand;

public interface PredictionResultRepository extends JpaRepository<PredictionResult, Long> {

    Page<PredictionResult> findByRiskBand(RiskBand riskBand, Pageable pageable);

    // plain SQL, so MySQL adds up exact decimals and rounds only the final sum.
    // A band without customers has no row in the answer.
    @Query(nativeQuery = true, value = """
            SELECT p.risk_band AS riskBand,
                   COUNT(*) AS total,
                   COUNT(CASE WHEN p.action_status = 'PENDING' THEN 1 END) AS pending,
                   COALESCE(ROUND(SUM(CASE WHEN p.action_status = 'PENDING'
                                           THEN c.monthly_charges * p.churn_probability END), 2), 0) AS revenueAtRisk
            FROM prediction_result p
            JOIN customer c ON c.id = p.customer_id
            GROUP BY p.risk_band
            """)
    List<BandTotals> addUpBands();

    Optional<PredictionResult> findByCustomerId(Long customerId);

    boolean existsByCustomerId(Long customerId);

    // Changes the status only, so it can't write back an old score while a scan is running.
    // Returns 0 if there is nothing to change: no such prediction, or already unflagged.
    @Modifying
    @Query("update PredictionResult p set p.actionStatus = ActionStatus.UNFLAGGED"
            + " where p.customerId = ?1 and p.actionStatus = ActionStatus.PENDING")
    int markUnflagged(Long customerId);
}
