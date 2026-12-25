package io.github.mtaneja29.ecrp.database;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Parent of the tests that need a real MySQL. They DELETE data, so the address is fixed here:
 * port 3307 (never the usual 3306) and a database of their own. Each subclass carries
 * @EnabledIfEnvironmentVariable itself, because JUnit does not inherit it from a parent class.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://127.0.0.1:3307/ecrp_test?createDatabaseIfNotExist=true",
        "spring.datasource.username=root",
        "spring.datasource.password=",
        "spring.flyway.clean-disabled=false"})
abstract class DatabaseTest {

    @Autowired
    protected JdbcTemplate jdbc;

    @BeforeEach
    void emptyTables() {
        jdbc.update("DELETE FROM customer"); // predictions and history go with them (ON DELETE CASCADE)
    }

    protected long addCustomer(String externalId) {
        jdbc.update("INSERT INTO customer (external_id, tenure) VALUES (?, 5)", externalId);
        return jdbc.queryForObject("SELECT id FROM customer WHERE external_id = ?", Long.class, externalId);
    }

    protected void addPrediction(long customerId, double probability, String actionStatus) {
        jdbc.update("INSERT INTO prediction_result (customer_id, churn_probability, risk_band, action_status)"
                + " VALUES (?, ?, 'LOW', ?)", customerId, probability, actionStatus);
    }

    protected int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
