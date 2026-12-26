package io.github.mtaneja29.ecrp.database;

import static io.github.mtaneja29.ecrp.TestCsv.HEADER;
import static io.github.mtaneja29.ecrp.TestCsv.file;
import static io.github.mtaneja29.ecrp.TestCsv.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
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
        long old = addCustomer("OLD");
        addPrediction(old, 0.1, "PENDING");
        dashboardService.unflag(old);

        uploadService.load(file(HEADER + row("NEW1", "0", "") + row("NEW2", "5", "149.25")));

        assertThat(jdbc.queryForList("SELECT external_id FROM customer ORDER BY id", String.class))
                .containsExactly("NEW1", "NEW2");
        assertThat(count("prediction_result")).isZero();
        assertThat(count("action_history")).isZero();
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
    @Timeout(20) // MySQL itself would give up only after 50 seconds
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

    @Test
    @Timeout(20) // as above
    void undoDuringALongUploadSaysBusyToo() {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "UNFLAGGED");

        transactionTemplate.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM customer");

            assertThatThrownBy(CompletableFuture.runAsync(() -> dashboardService.undoUnflag(asha))::join)
                    .hasCauseInstanceOf(DataBusyException.class);
        });
    }

    @Test
    void unflagThatFailsHalfWayChangesNothing() {
        long asha = addCustomer("ASHA");
        long ravi = addCustomer("RAVI");
        addPrediction(ravi, 0.1, "PENDING");

        transactionTemplate.executeWithoutResult(status -> {
            // RAVI's status can still change, but this delete also locks the place in action_history
            // where RAVI's new row has to go
            jdbc.update("DELETE FROM customer WHERE id = ?", asha);

            assertThatThrownBy(CompletableFuture.runAsync(() -> dashboardService.unflag(ravi))::join)
                    .hasCauseInstanceOf(DataBusyException.class);
        });

        assertThat(jdbc.queryForList("SELECT action_status FROM prediction_result", String.class))
                .containsExactly("PENDING");
        assertThat(count("action_history")).isZero();
    }
}
