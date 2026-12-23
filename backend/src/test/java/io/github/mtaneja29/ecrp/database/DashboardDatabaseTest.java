package io.github.mtaneja29.ecrp.database;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;

import io.github.mtaneja29.ecrp.dao.CustomerRepository;
import io.github.mtaneja29.ecrp.dto.BandCount;
import io.github.mtaneja29.ecrp.dto.BandFilter;
import io.github.mtaneja29.ecrp.dto.CustomerReview;
import io.github.mtaneja29.ecrp.dto.DashboardCounts;
import io.github.mtaneja29.ecrp.dto.DashboardView;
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

    @Test
    void bandAndStatusAreReadFromTheWordsInTheDatabase() {
        addPrediction(addCustomer("ASHA"), 0.1, "UNFLAGGED"); // its band is LOW

        DashboardView view = dashboardService.getDashboard(BandFilter.LOW, 0);

        assertThat(view.counts().low()).isEqualTo(new BandCount(1, 0));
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
        jdbc.update("UPDATE prediction_result SET risk_band = 'HIGH' WHERE churn_probability > 0.8");
        jdbc.update("UPDATE prediction_result SET risk_band = 'MEDIUM' WHERE churn_probability BETWEEN 0.4 AND 0.8");

        DashboardView medium = dashboardService.getDashboard(BandFilter.MEDIUM, 0);

        assertThat(medium.rows()).extracting(RiskRow::externalId).containsExactly("MEENA", "RAVI");
        assertThat(medium.counts()).isEqualTo(new DashboardCounts(5,
                new BandCount(4, 3), new BandCount(1, 1), new BandCount(2, 1), new BandCount(1, 1)));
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
}
