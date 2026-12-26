package io.github.mtaneja29.ecrp.controller;

import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import io.github.mtaneja29.ecrp.TestCsv;
import io.github.mtaneja29.ecrp.dto.CustomerDetails;
import io.github.mtaneja29.ecrp.dto.CustomerReview;
import io.github.mtaneja29.ecrp.dto.PredictionDetails;
import io.github.mtaneja29.ecrp.dto.UploadReceipt;
import io.github.mtaneja29.ecrp.entity.ActionStatus;
import io.github.mtaneja29.ecrp.entity.Customer;
import io.github.mtaneja29.ecrp.entity.PredictionResult;
import io.github.mtaneja29.ecrp.entity.RiskBand;
import io.github.mtaneja29.ecrp.service.CustomerNotFoundException;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.DataBusyException;
import io.github.mtaneja29.ecrp.service.MlServiceException;
import io.github.mtaneja29.ecrp.service.MlServiceUnreachableException;
import io.github.mtaneja29.ecrp.service.ScanService;
import io.github.mtaneja29.ecrp.service.UploadService;

/** Answers and status codes of the JSON API. Starts only the web layer; the services are mocks. */
@AutoConfigureMockMvc(addFilters = false) // no login here; AccessTest checks who may do what
@WebMvcTest(RestApiController.class)
class RestApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UploadService uploadService;

    @MockitoBean
    private ScanService scanService;

    @MockitoBean
    private DashboardService dashboardService;

    @Test
    void badFileIs400WithTheReason() throws Exception {
        when(uploadService.load(any()))
                .thenThrow(new IllegalArgumentException("CSV is missing required columns: [tenure]"));

        mockMvc.perform(multipart("/api/upload").file(TestCsv.file("name\nAsha\n")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("CSV is missing required columns: [tenure]"));
    }

    @Test
    void uploadReturnsItsReceiptAndWhyScoringFailed() throws Exception {
        when(uploadService.load(any())).thenReturn(new UploadReceipt(1, 1, 0, List.of()));
        when(scanService.scanAll()).thenReturn(1)
                .thenThrow(new MlServiceException("the ML service rejected the request"))
                .thenThrow(new IllegalStateException("secret table name"));

        uploadAndExpectScoringError(null);
        uploadAndExpectScoringError("the ML service rejected the request");
        uploadAndExpectScoringError("unexpected error");
    }

    private void uploadAndExpectScoringError(String scoringError) throws Exception {
        mockMvc.perform(multipart("/api/upload").file(TestCsv.file("any")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receipt.rowsLoaded").value(1))
                .andExpect(jsonPath("$.scoringError").value(scoringError));
    }

    @Test
    void scanAndClearWhileBusyAre409() throws Exception {
        when(scanService.scanAll()).thenThrow(new DataBusyException());
        doThrow(new DataBusyException()).when(dashboardService).clearAll();

        mockMvc.perform(post("/api/scan"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(new DataBusyException().getMessage()));
        mockMvc.perform(delete("/api/customers")).andExpect(status().isConflict());
    }

    @Test
    void unflagAndItsUndoDuringAnUploadAre409() throws Exception {
        doThrow(new DataBusyException()).when(dashboardService).unflag(7L);
        doThrow(new DataBusyException()).when(dashboardService).undoUnflag(7L);

        mockMvc.perform(post("/api/customers/7/unflag")).andExpect(status().isConflict());
        mockMvc.perform(post("/api/customers/7/undo-unflag")).andExpect(status().isConflict());
    }

    @Test
    void scanWithMlServiceDownIs503() throws Exception {
        when(scanService.scanAll()).thenThrow(new MlServiceUnreachableException(null));

        mockMvc.perform(post("/api/scan")).andExpect(status().isServiceUnavailable());
    }

    @Test
    void scanWithAnUnusableAnswerFromTheMlServiceIs502() throws Exception {
        when(scanService.scanAll()).thenThrow(new MlServiceException("the ML service rejected the request"));

        mockMvc.perform(post("/api/scan"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("the ML service rejected the request"));
    }

    @Test
    void unknownCustomerIs404WithTheReason() throws Exception {
        when(dashboardService.getReview(7L)).thenThrow(new CustomerNotFoundException("No customer with id 7"));
        doThrow(new CustomerNotFoundException("Customer 7 no longer exists")).when(dashboardService).unflag(7L);
        doThrow(new CustomerNotFoundException("Customer 7 no longer exists")).when(dashboardService).undoUnflag(7L);

        mockMvc.perform(get("/api/customers/7"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No customer with id 7"));
        mockMvc.perform(post("/api/customers/7/unflag")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/customers/7/undo-unflag")).andExpect(status().isNotFound());
    }

    @Test
    void unknownBandIs400AndNamesTheRealOnes() throws Exception {
        mockMvc.perform(get("/api/customers?band=banana"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(
                        "Invalid value for band (allowed: [HIGH, MEDIUM, LOW, ALL])"));
    }

    @ParameterizedTest
    @CsvSource({"/api/customers?page=abc, page", "/api/customers/abc, id"})
    void textInsteadOfANumberIs400(String url, String name) throws Exception {
        mockMvc.perform(get(url))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid value for " + name));
    }

    @Test
    void probabilityIsANumberAndThePredictionHasNoCustomerId() throws Exception {
        PredictionResult prediction = new PredictionResult();
        prediction.setCustomerId(7L);
        prediction.setChurnProbability(0.865);
        prediction.setRiskBand(RiskBand.HIGH);
        prediction.setActionStatus(ActionStatus.PENDING);
        when(dashboardService.getReview(7L)).thenReturn(new CustomerReview(
                CustomerDetails.from(new Customer()), PredictionDetails.from(prediction), List.of(), List.of()));

        // is(...) on purpose: a plain value(0.865) would also accept the text "0.865"
        mockMvc.perform(get("/api/customers/7"))
                .andExpect(jsonPath("$.prediction.churnProbability").value(is(0.865)))
                .andExpect(jsonPath("$.prediction.riskBand").value("HIGH"))
                .andExpect(jsonPath("$.prediction.customerId").doesNotExist());
    }

    @Test
    void unexpectedErrorIs500WithoutTheDetails() throws Exception {
        when(dashboardService.getReview(7L)).thenThrow(new IllegalStateException("secret table name"));

        mockMvc.perform(get("/api/customers/7"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Something went wrong. The problem has been logged."));
    }
}
