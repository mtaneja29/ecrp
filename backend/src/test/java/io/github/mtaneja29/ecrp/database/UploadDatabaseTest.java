package io.github.mtaneja29.ecrp.database;

import static io.github.mtaneja29.ecrp.TestCsv.HEADER;
import static io.github.mtaneja29.ecrp.TestCsv.file;
import static io.github.mtaneja29.ecrp.TestCsv.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.mtaneja29.ecrp.service.CustomerNotFoundException;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.DataBusyException;
import io.github.mtaneja29.ecrp.service.UploadService;

@EnabledIfEnvironmentVariable(named = "ECRP_DB_TESTS", matches = "true")
class UploadDatabaseTest extends DatabaseTest {

    @Autowired
    private UploadService uploadService;

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void goodFileReplacesTheOldCustomersAndScores() {
        addPrediction(addCustomer("OLD"), 0.1, "PENDING");

        uploadService.load(file(HEADER + row("NEW1", "0", "") + row("NEW2", "5", "149.25")));

        assertThat(jdbc.queryForList("SELECT external_id FROM customer ORDER BY id", String.class))
                .containsExactly("NEW1", "NEW2");
        assertThat(count("prediction_result")).isZero();
    }

    @Test
    void fileThatBreaksHalfWayLeavesTheOldDataAlone() {
        addPrediction(addCustomer("OLD"), 0.1, "UNFLAGGED");

        // the first batch of 1000 rows is already in MySQL when the broken quote is reached
        StringBuilder text = new StringBuilder(HEADER);
        for (int i = 1; i <= 1500; i++) {
            text.append(row("NEW" + i, "5", "149.25"));
        }
        text.append("NEW1501,\"never closed\n");
        assertThatThrownBy(() -> uploadService.load(file(text.toString())))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(jdbc.queryForList("SELECT external_id FROM customer", String.class)).containsExactly("OLD");
        assertThat(jdbc.queryForList("SELECT action_status FROM prediction_result", String.class))
                .containsExactly("UNFLAGGED");
    }

    @Test
    void pageOpenedBeforeAnUploadCannotUnflagSomeoneElse() {
        jdbc.execute("ALTER TABLE customer AUTO_INCREMENT = 1"); // the first id, the one most likely to be reused
        long old = addCustomer("OLD");
        addPrediction(old, 0.1, "PENDING");

        uploadService.load(file(HEADER + row("NEW", "5", "149.25")));
        addPrediction(jdbc.queryForObject("SELECT id FROM customer", Long.class), 0.9, "PENDING");

        assertThatThrownBy(() -> dashboardService.unflag(old)).isInstanceOf(CustomerNotFoundException.class);
        assertThat(jdbc.queryForList("SELECT action_status FROM prediction_result", String.class))
                .containsExactly("PENDING");
    }

    @Test
    void unflagDuringALongUploadSaysBusyInsteadOfHanging() {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");

        transactionTemplate.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM customer"); // what an upload does first; not committed yet

            // the agent's click arrives on another thread, as it would in the real app
            assertThatThrownBy(CompletableFuture.runAsync(() -> dashboardService.unflag(asha))::join)
                    .hasCauseInstanceOf(DataBusyException.class);
        });
    }
}
