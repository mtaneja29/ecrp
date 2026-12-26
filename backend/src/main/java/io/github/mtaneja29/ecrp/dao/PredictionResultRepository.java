package io.github.mtaneja29.ecrp.dao;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import io.github.mtaneja29.ecrp.dto.ChartStep;
import io.github.mtaneja29.ecrp.entity.ActionStatus;
import io.github.mtaneja29.ecrp.entity.PredictionResult;
import io.github.mtaneja29.ecrp.entity.RiskBand;

public interface PredictionResultRepository extends JpaRepository<PredictionResult, Long> {

    Page<PredictionResult> findByRiskBand(RiskBand riskBand, Pageable pageable);

    // locate() = the position of the text inside the id, 0 if it isn't there. Unlike LIKE, it has no
    // special characters. Capital and small letters count as the same
    @Query("""
            select p from PredictionResult p join Customer c on c.id = p.customerId
            where p.riskBand in ?1 and locate(?2, c.externalId) > 0
            """)
    Page<PredictionResult> search(Collection<RiskBand> riskBands, String partOfId, Pageable pageable);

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

    // The same sum for every percent of churn risk. A percent without pending customers has no row
    @Query(nativeQuery = true, value = """
            SELECT LEAST(FLOOR(p.churn_probability * 100), 99) AS percent,
                   COUNT(*) AS pending,
                   ROUND(SUM(c.monthly_charges * p.churn_probability), 2) AS revenueAtRisk
            FROM prediction_result p
            JOIN customer c ON c.id = p.customer_id
            WHERE p.action_status = 'PENDING'
            GROUP BY percent
            ORDER BY percent
            """)
    List<ChartStep> addUpPercents();

    Optional<PredictionResult> findByCustomerId(Long customerId);

    boolean existsByCustomerId(Long customerId);

    // Changes the status only, so it can't write back an old score while a scan is running.
    // Returns 0 if there is nothing to change: no such prediction, or its status is not oldStatus.
    @Modifying
    @Query("update PredictionResult p set p.actionStatus = ?3 where p.customerId = ?1 and p.actionStatus = ?2")
    int changeStatus(Long customerId, ActionStatus oldStatus, ActionStatus newStatus);
}
