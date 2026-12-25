package io.github.mtaneja29.ecrp.dao;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Saves scan results with plain SQL, because JPA has no "insert or update" in one statement. */
@Repository
public class ScoreDao {

    // action_status is missing from the UPDATE part on purpose: a rescan must not undo an agent's decision
    private static final String SAVE_SCORE = """
            INSERT INTO prediction_result
                (customer_id, churn_probability, risk_band, reasons, assessed_at, action_status)
            VALUES (?, ?, ?, ?, ?, 'PENDING') AS new
            ON DUPLICATE KEY UPDATE
                churn_probability = new.churn_probability,
                risk_band = new.risk_band,
                reasons = new.reasons,
                assessed_at = new.assessed_at
            """;

    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public ScoreDao(JdbcTemplate theJdbcTemplate) {
        jdbcTemplate = theJdbcTemplate;
    }

    /**
     * Saves all the rows or none of them.
     *
     * @param rows customer id, churn probability, risk band, reasons (one per line), assessed at
     */
    @Transactional
    public void saveScores(List<Object[]> rows) {
        jdbcTemplate.batchUpdate(SAVE_SCORE, rows);
    }
}
