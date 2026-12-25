package io.github.mtaneja29.ecrp.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import io.github.mtaneja29.ecrp.TestCsv;
import io.github.mtaneja29.ecrp.dto.BandCount;
import io.github.mtaneja29.ecrp.dto.BandFilter;
import io.github.mtaneja29.ecrp.dto.CustomerDetails;
import io.github.mtaneja29.ecrp.dto.CustomerReview;
import io.github.mtaneja29.ecrp.dto.DashboardCounts;
import io.github.mtaneja29.ecrp.dto.DashboardView;
import io.github.mtaneja29.ecrp.dto.PredictionDetails;
import io.github.mtaneja29.ecrp.dto.RiskRow;
import io.github.mtaneja29.ecrp.dto.UploadReceipt;
import io.github.mtaneja29.ecrp.entity.ActionStatus;
import io.github.mtaneja29.ecrp.entity.Customer;
import io.github.mtaneja29.ecrp.entity.PredictionResult;
import io.github.mtaneja29.ecrp.entity.RiskBand;
import io.github.mtaneja29.ecrp.service.CustomerNotFoundException;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.DataBusyException;
import io.github.mtaneja29.ecrp.service.MlServiceUnreachableException;
import io.github.mtaneja29.ecrp.service.ScanService;
import io.github.mtaneja29.ecrp.service.UploadService;

/** What the HTML pages show, above all when something goes wrong. */
@AutoConfigureMockMvc(addFilters = false) // no login here; AccessTest checks who may do what
@WebMvcTest({UploadController.class, DashboardController.class})
class PagesTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UploadService uploadService;

    @MockitoBean
    private ScanService scanService;

    @MockitoBean
    private DashboardService dashboardService;

    @Test
    void uploadPageShowsWhyTheFileWasRefused() throws Exception {
        when(uploadService.load(any())).thenThrow(new IllegalArgumentException("no valid rows"));

        mockMvc.perform(multipart("/upload").file(TestCsv.file("name\nAsha\n")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("your existing data was not changed: no valid rows")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/dashboard/scan", "/dashboard/clear"})
    void busyGoesBackToTheDashboardWithAMessage(String url) throws Exception {
        when(scanService.scanAll()).thenThrow(new DataBusyException());
        doThrow(new DataBusyException()).when(dashboardService).clearAll();

        mockMvc.perform(post(url))
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(flash().attribute("errorMessage", new DataBusyException().getMessage()));
    }

    @Test
    void unflagOfAnUnknownCustomerGoesBackToTheDashboardWithAMessage() throws Exception {
        doThrow(new CustomerNotFoundException("Customer 7 no longer exists")).when(dashboardService).unflag(7L);

        mockMvc.perform(post("/dashboard/customer/7/unflag"))
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(flash().attribute("errorMessage", "Customer 7 no longer exists"));
    }

    @Test
    void rescanWithMlServiceDownSaysTheOldScoresAreKept() throws Exception {
        when(scanService.scanAll()).thenThrow(new MlServiceUnreachableException(null));

        mockMvc.perform(post("/dashboard/scan"))
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(flash().attribute("errorMessage", containsString("keep their previous scores")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/dashboard/customer/abc", "/dashboard?page=abc"})
    void mistypedAddressGoesBackToTheDashboardWithAMessage(String url) throws Exception {
        mockMvc.perform(get(url))
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(flash().attribute("errorMessage", "That link is not valid."));
    }

    @Test
    void unknownBandShowsTheHighRiskCustomers() throws Exception {
        when(dashboardService.getDashboard(BandFilter.HIGH, 0)).thenReturn(dashboardWithAsha());

        mockMvc.perform(get("/dashboard?band=banana"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("ASHA")));
    }

    @Test
    void probabilityIsShownAsARoundedPercentageInTheColourOfItsBand() throws Exception {
        when(dashboardService.getDashboard(BandFilter.HIGH, 0)).thenReturn(dashboardWithAsha());

        // Thymeleaf's own #numbers.formatPercent would show 0.1%
        mockMvc.perform(get("/dashboard"))
                .andExpect(content().string(containsString("<td>0.2%</td>")))
                .andExpect(content().string(containsString("badge bg-danger")))
                .andExpect(content().string(containsString("btn btn-sm btn-danger")))
                .andExpect(content().string(containsString("band=HIGH&amp;page=1")));
    }

    @Test
    void reviewPageShowsTheCustomerTheColourOfTheBandAndTheLocalTime() throws Exception {
        Customer asha = new Customer();
        asha.setId(7L);
        asha.setExternalId("ASHA");
        PredictionResult prediction = new PredictionResult();
        prediction.setChurnProbability(0.865);
        prediction.setRiskBand(RiskBand.HIGH);
        prediction.setAssessedAt(LocalDateTime.of(2026, 1, 15, 14, 30).atZone(ZoneId.systemDefault()).toInstant());
        when(dashboardService.getReview(7L)).thenReturn(new CustomerReview(
                CustomerDetails.from(asha), PredictionDetails.from(prediction),
                List.of("Month-to-month contract"), List.of()));

        mockMvc.perform(get("/dashboard/customer/7"))
                .andExpect(content().string(containsString("ASHA")))
                .andExpect(content().string(containsString("86.5%")))
                .andExpect(content().string(containsString("badge ms-2 bg-danger")))
                .andExpect(content().string(containsString("Month-to-month contract")))
                .andExpect(content().string(containsString("15 Jan 2026 14:30")));
    }

    @Test
    void uploadPageWarnsWhenScoringFailsWithoutShowingInternalDetails() throws Exception {
        when(uploadService.load(any())).thenReturn(new UploadReceipt(1, 1, 0, List.of()));
        when(scanService.scanAll()).thenThrow(new IllegalArgumentException("secret table name"));

        mockMvc.perform(multipart("/upload").file(TestCsv.file("any")))
                .andExpect(content().string(containsString("Data loaded, but scoring failed: unexpected error.")));
    }

    @Test
    void unexpectedErrorIsNotRedirectedBackToTheSamePage() {
        when(dashboardService.getDashboard(BandFilter.HIGH, 0)).thenThrow(new IllegalArgumentException("a bug"));

        assertThatThrownBy(() -> mockMvc.perform(get("/dashboard")))
                .hasCauseInstanceOf(IllegalArgumentException.class);
    }

    private DashboardView dashboardWithAsha() {
        RiskRow asha = new RiskRow(7L, "ASHA", "One year", 5, 29.85, 0.0015, RiskBand.HIGH, ActionStatus.PENDING);
        BandCount one = new BandCount(1, 1, new BigDecimal("0.04"));
        BandCount none = new BandCount(0, 0, BigDecimal.ZERO);
        return new DashboardView(new DashboardCounts(1, one, one, none, none), BandFilter.HIGH, 0, 2, List.of(asha));
    }
}
