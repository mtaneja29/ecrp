package io.github.mtaneja29.ecrp.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

@EnabledIfEnvironmentVariable(named = "ECRP_DB_TESTS", matches = "true")
class MigrationDatabaseTest extends DatabaseTest {

    @Autowired
    private Flyway flyway;

    @Test
    void newDatabaseAllowsOnePredictionPerCustomer() {
        flyway.clean();
        flyway.migrate();

        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");
        assertThatThrownBy(() -> addPrediction(asha, 0.2, "PENDING"))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void databaseMadeBeforeFlywayIsAdoptedAndItsDuplicatesRemoved() {
        flyway.clean();
        new ResourceDatabasePopulator(new ClassPathResource(
                "db/migration/V1__create_customer_and_prediction_tables.sql")).execute(jdbc.getDataSource());
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");
        addPrediction(asha, 0.2, "PENDING");
        long ravi = addCustomer("RAVI");
        addPrediction(ravi, 0.3, "UNFLAGGED");
        addPrediction(ravi, 0.4, "PENDING");

        flyway.migrate();

        // the newest is kept, unless an agent already unflagged an older one
        assertThat(jdbc.queryForList("SELECT CAST(churn_probability AS CHAR) FROM prediction_result"
                + " ORDER BY customer_id", String.class))
                .containsExactly("0.2000", "0.3000");
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("2");
    }
}
