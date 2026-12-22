package io.github.mtaneja29.ecrp.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.ResourceAccessException;

import io.github.mtaneja29.ecrp.TestCsv;
import io.github.mtaneja29.ecrp.dto.UploadReceipt;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.DataBusyException;
import io.github.mtaneja29.ecrp.service.ScanService;
import io.github.mtaneja29.ecrp.service.UploadService;

/** Status codes of the JSON API. Starts only the web layer; the services are mocks. */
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
    void uploadStillReturnsItsReceiptWhenScoringFails() throws Exception {
        when(uploadService.load(any())).thenReturn(new UploadReceipt(1, 1, 0, List.of()));
        when(scanService.scanAll()).thenThrow(new IllegalArgumentException("invalid ML service address"));

        mockMvc.perform(multipart("/api/upload").file(TestCsv.file("any")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rowsLoaded").value(1));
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
    void scanWithMlServiceDownIs503() throws Exception {
        when(scanService.scanAll()).thenThrow(new ResourceAccessException("connection refused"));

        mockMvc.perform(post("/api/scan")).andExpect(status().isServiceUnavailable());
    }

    @Test
    void unflagOfAnUnknownCustomerIs404() throws Exception {
        doThrow(new IllegalArgumentException("Customer 7 no longer exists")).when(dashboardService).unflag(7L);

        mockMvc.perform(post("/api/customers/7/unflag")).andExpect(status().isNotFound());
    }
}
