package io.github.mtaneja29.ecrp.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import io.github.mtaneja29.ecrp.dao.CustomerRepository;
import io.github.mtaneja29.ecrp.dto.BandCount;
import io.github.mtaneja29.ecrp.dto.BandFilter;
import io.github.mtaneja29.ecrp.dto.ChartStep;
import io.github.mtaneja29.ecrp.dto.CustomerReview;
import io.github.mtaneja29.ecrp.dto.DashboardCounts;
import io.github.mtaneja29.ecrp.dto.DashboardView;
import io.github.mtaneja29.ecrp.dto.HistoryEntry;
import io.github.mtaneja29.ecrp.dto.RiskRow;
import io.github.mtaneja29.ecrp.entity.ActionStatus;
import io.github.mtaneja29.ecrp.entity.RiskBand;
import io.github.mtaneja29.ecrp.service.CustomerNotFoundException;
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

        DashboardView view = dashboardService.getDashboard(BandFilter.LOW, "", 0);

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

        DashboardView view = dashboardService.getDashboard(BandFilter.ALL, "", Integer.MAX_VALUE);

        assertThat(view.page()).isEqualTo(1);
        assertThat(view.rows()).hasSize(1);
        assertThat(dashboardService.getDashboard(BandFilter.ALL, "", -1).page()).isZero();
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

        DashboardView medium = dashboardService.getDashboard(BandFilter.MEDIUM, "", 0);

        assertThat(medium.rows()).extracting(RiskRow::externalId).containsExactly("MEENA", "RAVI");
        assertThat(medium.counts()).isEqualTo(new DashboardCounts(5,
                band(4, 3, "15.00"), band(1, 1, "9.00"), band(2, 1, "5.00"), band(1, 1, "1.00")));
        assertThat(dashboardService.getDashboard(BandFilter.HIGH, "", 0).rows())
                .extracting(RiskRow::externalId).containsExactly("ASHA");
    }

    @Test
    void searchFindsPartOfTheIdInTheChosenBand() {
        addPrediction(addCustomer("7590-VHVEG"), 0.1, "PENDING");
        addPrediction(addCustomer("5575-GNVDE"), 0.2, "PENDING");
        addPrediction(addCustomer("1175-90VHX"), 0.9, "PENDING");
        jdbc.update("UPDATE prediction_result SET risk_band = 'HIGH' WHERE churn_probability > 0.8");

        assertThat(search(BandFilter.ALL, " vh ")).containsExactly("1175-90VHX", "7590-VHVEG");
        assertThat(search(BandFilter.LOW, "vh")).containsExactly("7590-VHVEG");
        assertThat(search(BandFilter.ALL, "%")).isEmpty(); // not a wildcard
        assertThat(search(BandFilter.ALL, " ")).hasSize(3);

        DashboardView view = dashboardService.getDashboard(BandFilter.ALL, "vh", 5);
        assertThat(view.totalRows()).isEqualTo(2);
        assertThat(view.page()).isZero(); // page 5 doesn't exist
        assertThat(view.counts().totalCustomers()).isEqualTo(3); // the summary stays about everyone
    }

    private List<String> search(BandFilter band, String search) {
        return dashboardService.getDashboard(band, search, 0).rows().stream().map(RiskRow::externalId).toList();
    }

    @Test
    void customersWithTheSameRiskAreOnOnePageOnly() {
        for (int i = 1; i <= 45; i++) {
            addPrediction(addCustomer("C" + i), 0.1, "PENDING");
        }

        List<String> allPages = Stream.of(0, 1, 2)
                .flatMap(page -> dashboardService.getDashboard(BandFilter.LOW, "", page).rows().stream())
                .map(RiskRow::externalId).toList();

        assertThat(allPages).hasSize(45).doesNotHaveDuplicates();
    }

    @Test
    void chartAddsUpPendingCustomersPerPercent() {
        addPrediction(addCustomer("ASHA"), 0.5300, "PENDING");
        addPrediction(addCustomer("RAVI"), 0.5399, "PENDING");
        addPrediction(addCustomer("MEENA"), 0.5350, "UNFLAGGED");
        addPrediction(addCustomer("OMAR"), 0.5299, "PENDING");
        addPrediction(addCustomer("LENA"), 1, "PENDING");
        jdbc.update("UPDATE customer SET monthly_charges = 100");

        assertThat(dashboardService.getChart()).containsExactly(
                new ChartStep(52, 1, new BigDecimal("52.99")),
                new ChartStep(53, 2, new BigDecimal("106.99")),
                new ChartStep(99, 1, new BigDecimal("100.00")));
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

        DashboardCounts counts = dashboardService.getDashboard(BandFilter.LOW, "", 0).counts();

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
    void undoMakesTheCustomerPendingAgainAndHasItsOwnHistoryLine() {
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");

        dashboardService.undoUnflag(asha); // nothing to undo yet: fine, but changes nothing
        dashboardService.unflag(asha);
        dashboardService.undoUnflag(asha);
        dashboardService.undoUnflag(asha);

        CustomerReview review = dashboardService.getReview(asha);
        assertThat(review.prediction().actionStatus()).isEqualTo(ActionStatus.PENDING);
        assertThat(review.history()).extracting(HistoryEntry::action)
                .containsExactly(ActionStatus.PENDING, ActionStatus.UNFLAGGED);
    }

    @Test
    void undoChangesOnlyTheCustomerItWasAskedFor() {
        long asha = addCustomer("ASHA");
        long ravi = addCustomer("RAVI");
        addPrediction(asha, 0.1, "UNFLAGGED");
        addPrediction(ravi, 0.1, "UNFLAGGED");

        dashboardService.undoUnflag(asha);

        assertThat(dashboardService.getReview(ravi).prediction().actionStatus()).isEqualTo(ActionStatus.UNFLAGGED);
        assertThat(dashboardService.getReview(ravi).history()).isEmpty();
    }

    @Test
    void undoForACustomerWithoutAScoreIsRefused() {
        long asha = addCustomer("ASHA"); // not scored yet

        assertThatThrownBy(() -> dashboardService.undoUnflag(asha)).isInstanceOf(CustomerNotFoundException.class);
        assertThatThrownBy(() -> dashboardService.undoUnflag(asha + 1)).isInstanceOf(CustomerNotFoundException.class);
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
