package io.github.mtaneja29.ecrp.database;

import static io.github.mtaneja29.ecrp.TestCsv.HEADER;
import static io.github.mtaneja29.ecrp.TestCsv.file;
import static io.github.mtaneja29.ecrp.TestCsv.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import io.github.mtaneja29.ecrp.dao.CustomerRepository;
import io.github.mtaneja29.ecrp.dao.ScoreDao;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.DataBusyException;
import io.github.mtaneja29.ecrp.service.DataLock;
import io.github.mtaneja29.ecrp.service.MlServiceException;
import io.github.mtaneja29.ecrp.service.MlServiceUnreachableException;
import io.github.mtaneja29.ecrp.service.ScanServiceImpl;
import io.github.mtaneja29.ecrp.service.UploadService;

@EnabledIfEnvironmentVariable(named = "ECRP_DB_TESTS", matches = "true")
class ScanDatabaseTest extends DatabaseTest {

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private UploadService uploadService;

    @Autowired
    private ScoreDao scoreDao;

    @Autowired
    private DataLock dataLock;

    private FakeMlService mlService;
    private ScanServiceImpl scanService;

    @BeforeEach
    void startFakeMlService() throws Exception {
        mlService = new FakeMlService();
        scanService = new ScanServiceImpl(customers, scoreDao, dataLock, mlService.url());
    }

    @AfterEach
    void stopFakeMlService() {
        mlService.close();
    }

    @Test
    void rescanUpdatesTheScoreButKeepsTheAgentsDecision() {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "UNFLAGGED");

        assertThat(scanService.scanAll()).isEqualTo(1);

        assertPrediction(asha, "0.9000", "HIGH", "UNFLAGGED");
    }

    @Test
    void unflagDuringAScanIsNotUndone() {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");
        mlService.duringScan = () -> dashboardService.unflag(asha);

        scanService.scanAll();

        assertPrediction(asha, "0.9000", "HIGH", "UNFLAGGED");
    }

    @Test
    void oldScoresSurviveWhenTheMlServiceIsDown() {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "UNFLAGGED");
        mlService.close();

        assertThatThrownBy(scanService::scanAll).isInstanceOf(MlServiceUnreachableException.class);

        assertPrediction(asha, "0.1000", "LOW", "UNFLAGGED");
    }

    @Test
    void oldScoresSurviveAnAnswerOfTheWrongLength() {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");
        mlService.missing = 1;

        assertThatThrownBy(scanService::scanAll).isInstanceOf(MlServiceException.class);

        assertPrediction(asha, "0.1000", "LOW", "PENDING");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"BANANA\"", "null"})
    void answerWithoutAUsableBandIsRefused(String band) {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");
        mlService.band = band;

        assertThatThrownBy(scanService::scanAll).isInstanceOf(MlServiceException.class);

        assertPrediction(asha, "0.1000", "LOW", "PENDING");
    }

    @Test
    void customerDataInARefusalFromTheMlServiceIsNotPassedOn() {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");
        mlService.status = 422;

        assertThatThrownBy(scanService::scanAll)
                .isExactlyInstanceOf(MlServiceException.class)
                .hasMessage("the ML service rejected the request (HTTP 422).")
                .hasNoCause();

        assertPrediction(asha, "0.1000", "LOW", "PENDING");
    }

    @Test
    void scanUploadAndClearAreRefusedWhileAScanRuns() {
        long asha = addCustomer("ASHA");
        List<Throwable> refusals = new ArrayList<>();
        mlService.duringScan = () -> {
            mlService.duringScan = () -> { };
            refusals.add(catchThrowable(scanService::scanAll));
            refusals.add(catchThrowable(() -> uploadService.load(file(HEADER + row("NEW", "5", "149.25")))));
            refusals.add(catchThrowable(dashboardService::clearAll));
        };

        assertThat(scanService.scanAll()).isEqualTo(1);

        assertThat(refusals).hasSize(3).allMatch(refusal -> refusal instanceof DataBusyException);
        assertThat(count("prediction_result")).isEqualTo(1);
        assertPrediction(asha, "0.9000", "HIGH", "PENDING");

        // the scan is over, so the next one is allowed again
        assertThat(scanService.scanAll()).isEqualTo(1);
    }

    @Test
    void clearRemovesEverythingAndNeverReusesIds() {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");

        dashboardService.clearAll();

        assertThat(count("customer")).isZero();
        assertThat(count("prediction_result")).isZero();
        assertThat(addCustomer("NEW")).isGreaterThan(asha);

        dashboardService.clearAll(); // the lock was given back, so a second clear works
    }

    private void assertPrediction(long customerId, String probability, String band, String actionStatus) {
        Map<String, Object> row = jdbc.queryForMap("SELECT CAST(churn_probability AS CHAR) AS probability,"
                + " risk_band, action_status FROM prediction_result WHERE customer_id = ?", customerId);
        assertThat(row).containsEntry("probability", probability)
                .containsEntry("risk_band", band)
                .containsEntry("action_status", actionStatus);
    }
}
