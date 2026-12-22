-- Two scans at once could store two predictions for one customer.
-- Keep one per customer: the row an agent unflagged if there is one, otherwise the newest.
DELETE FROM prediction_result
WHERE id IN (
    SELECT id FROM (
        SELECT id,
               ROW_NUMBER() OVER (
                   PARTITION BY customer_id
                   ORDER BY action_status = 'UNFLAGGED' DESC, id DESC) AS position
        FROM prediction_result
    ) AS ranked
    WHERE position > 1
);

ALTER TABLE prediction_result
    ADD CONSTRAINT uk_prediction_customer UNIQUE (customer_id);
