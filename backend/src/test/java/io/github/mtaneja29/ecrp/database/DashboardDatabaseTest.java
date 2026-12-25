package io.github.mtaneja29.ecrp.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import io.github.mtaneja29.ecrp.dao.CustomerRepository;
import io.github.mtaneja29.ecrp.dto.BandCount;
import io.github.mtaneja29.ecrp.dto.BandFilter;
import io.github.mtaneja29.ecrp.dto.CustomerReview;
import io.github.mtaneja29.ecrp.dto.DashboardCounts;
import io.github.mtaneja29.ecrp.dto.DashboardView;
import io.github.mtaneja29.ecrp.dto.HistoryEntry;
import io.github.mtaneja29.ecrp.dto.RiskRow;
import io.github.mtaneja29.ecrp.entity.ActionStatus;
import io.github.mtaneja29.ecrp.entity.RiskBand;
import io.github.mtaneja29.ecrp.service.DashboardService;

@EnabledIfEnvironmentVariable(named = "ECRP_DB_TESTS", matches = "true")
class DashboardDatabaseTest extends DatabaseTest {

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private CustomerRepository customers;

    @AfterEach
    void logOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void bandAndStatusAreReadFromTheWordsInTheDatabase() {
        addPrediction(addCustomer("ASHA"), 0.1, "UNFLAGGED"); // its band is LOW

        DashboardView view = dashboardService.getDashboard(BandFilter.LOW, 0);

        assertThat(view.counts().low()).isEqualTo(band(1, 0, "0.00"));
        assertThat(view.rows()).singleElement().satisfies(row -> {
            assertThat(row.churnProbability()).isEqualTo(0.1);
            assertThat(row.riskBand()).isEqualTo(RiskBand.LOW);
            assertThat(row.actionStatus()).isEqualTo(ActionStatus.UNFLAGGED);
        });
    }

    @Test
    void hugePageNumberShowsTheLastPage() {
        for (int i = 1; i <= 21; i++) { // one more than fits on the first page
            addPrediction(addCustomer("C" + i), 0.1, "PENDING");
        }

        DashboardView view = dashboardService.getDashboard(BandFilter.ALL, Integer.MAX_VALUE);

        assertThat(view.page()).isEqualTo(1);
        assertThat(view.rows()).hasSize(1);
        assertThat(dashboardService.getDashboard(BandFilter.ALL, -1).page()).isZero();
    }

    @Test
    void eachTabShowsItsOwnBandWithTheHighestRiskFirst() {
        addPrediction(addCustomer("ASHA"), 0.9, "PENDING");
        addPrediction(addCustomer("RAVI"), 0.5, "PENDING");
        addPrediction(addCustomer("MEENA"), 0.6, "UNFLAGGED");
        addPrediction(addCustomer("OMAR"), 0.1, "PENDING");
        addCustomer("NEW"); // not scored yet
        jdbc.update("UPDATE customer SET monthly_charges = 10");
        jdbc.update("UPDATE prediction_result SET risk_band = 'HIGH' WHERE churn_probability > 0.8");
        jdbc.update("UPDATE prediction_result SET risk_band = 'MEDIUM' WHERE churn_probability BETWEEN 0.4 AND 0.8");

        DashboardView medium = dashboardService.getDashboard(BandFilter.MEDIUM, 0);

        assertThat(medium.rows()).extracting(RiskRow::externalId).containsExactly("MEENA", "RAVI");
        assertThat(medium.counts()).isEqualTo(new DashboardCounts(5,
                band(4, 3, "15.00"), band(1, 1, "9.00"), band(2, 1, "5.00"), band(1, 1, "1.00")));
        assertThat(dashboardService.getDashboard(BandFilter.HIGH, 0).rows())
                .extracting(RiskRow::externalId).containsExactly("ASHA");
    }

    @Test
    void reviewShowsEveryDatabaseColumnUnderItsOwnName() {
        addCustomer("RAVI"); // so that customer ids and prediction ids differ
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");
        jdbc.update("UPDATE customer SET gender = 'a', partner = 'b', dependents = 'c', phone_service = 'd',"
                + " multiple_lines = 'e', internet_service = 'f', online_security = 'g', online_backup = 'h',"
                + " device_protection = 'i', tech_support = 'j', streaming_tv = 'k', streaming_movies = 'l',"
                + " contract = 'm', paperless_billing = 'n', payment_method = 'o', senior_citizen = 1,"
                + " monthly_charges = 2, total_charges = 3");

        CustomerReview review = dashboardService.getReview(asha);

        assertThat(review.customer()).usingRecursiveComparison().isEqualTo(customers.findById(asha).orElseThrow());
        assertThat(review.prediction().churnProbability()).isEqualTo(0.1);
    }

    @Test
    void revenueAtRiskCountsPendingCustomersOnlyAndRoundsTheFinalSum() {
        addPrediction(addCustomer("ASHA"), 0.5, "PENDING");
        addPrediction(addCustomer("RAVI"), 0.5, "PENDING");
        addPrediction(addCustomer("MEENA"), 0.5, "UNFLAGGED");
        jdbc.update("UPDATE customer SET monthly_charges = 10.01");

        DashboardCounts counts = dashboardService.getDashboard(BandFilter.LOW, 0).counts();

        // 5.005 + 5.005; rounding each customer first would give 10.02
        assertThat(counts.low()).isEqualTo(band(3, 2, "10.01"));
        assertThat(counts.all()).isEqualTo(band(3, 2, "10.01"));
        assertThat(counts.high()).isEqualTo(band(0, 0, "0.00")); // nobody is in this band
    }

    @Test
    void historyHasOneRowPerRealChangeWithTheUserWhoMadeIt() {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("agent", null));

        dashboardService.unflag(asha);
        dashboardService.unflag(asha); // the second click is fine, but changes nothing

        assertThat(dashboardService.getReview(asha).history()).singleElement().satisfies(entry -> {
            assertThat(entry.action()).isEqualTo(ActionStatus.UNFLAGGED);
            assertThat(entry.username()).isEqualTo("agent");
            assertThat(entry.createdAt()).isCloseTo(Instant.now(), within(1, ChronoUnit.MINUTES));
        });
    }

    @Test
    void historyShowsTheNewestChangeFirst() {
        long ravi = addCustomer("RAVI"); // this change must not show up under ASHA
        addPrediction(ravi, 0.1, "PENDING");
        dashboardService.unflag(ravi);
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "UNFLAGGED");
        for (String user : List.of("first", "second")) {
            jdbc.update("INSERT INTO action_history (customer_id, action, username, created_at)"
                    + " VALUES (?, 'UNFLAGGED', ?, '2026-01-15 14:30:00')", asha, user);
        }

        assertThat(dashboardService.getReview(asha).history())
                .extracting(HistoryEntry::username).containsExactly("second", "first");
    }

    @Test
    void oldScoreWithoutReasonsIsNotTheSameAsAScoreWhereNothingStandsOut() {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");
        assertThat(dashboardService.getReview(asha).reasons()).singleElement().asString()
                .contains("Re-run predictions");

        jdbc.update("UPDATE prediction_result SET reasons = ''");
        assertThat(dashboardService.getReview(asha).reasons()).singleElement().asString()
                .contains("Nothing stands out");
    }

    @Test
    void timeSavedInTheServersLocalTimeKeepsItsMoment() {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");
        jdbc.update("UPDATE prediction_result SET assessed_at = '2026-01-15 14:30:00'");

        assertThat(dashboardService.getReview(asha).prediction().assessedAt())
                .isEqualTo(LocalDateTime.of(2026, 1, 15, 14, 30).atZone(ZoneId.systemDefault()).toInstant());
    }

    private BandCount band(long total, long pending, String revenueAtRisk) {
        return new BandCount(total, pending, new BigDecimal(revenueAtRisk));
    }
}
