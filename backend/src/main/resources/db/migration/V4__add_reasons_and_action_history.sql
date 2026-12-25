-- Why the model gave this score, one reason per line. NULL = scored before this column existed.
ALTER TABLE prediction_result
    ADD COLUMN reasons VARCHAR(500) NULL;

-- Who changed a customer's status, and when.
CREATE TABLE action_history (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id BIGINT      NOT NULL,
    action      VARCHAR(20) NOT NULL,
    username    VARCHAR(50) NOT NULL,
    created_at  DATETIME    NOT NULL,

    CONSTRAINT fk_history_customer
        FOREIGN KEY (customer_id) REFERENCES customer (id)
        ON DELETE CASCADE
);
