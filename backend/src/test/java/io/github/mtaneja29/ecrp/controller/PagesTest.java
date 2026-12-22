package io.github.mtaneja29.ecrp.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.ResourceAccessException;

import io.github.mtaneja29.ecrp.TestCsv;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.DataBusyException;
import io.github.mtaneja29.ecrp.service.ScanService;
import io.github.mtaneja29.ecrp.service.UploadService;

/** When something goes wrong, the HTML pages show a message and never an error page. */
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
        doThrow(new IllegalArgumentException("Customer 7 no longer exists")).when(dashboardService).unflag(7L);

        mockMvc.perform(post("/dashboard/customer/7/unflag"))
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(flash().attribute("errorMessage", "Customer 7 no longer exists"));
    }

    @Test
    void rescanWithMlServiceDownSaysTheOldScoresAreKept() throws Exception {
        when(scanService.scanAll()).thenThrow(new ResourceAccessException("connection refused"));

        mockMvc.perform(post("/dashboard/scan"))
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(flash().attribute("errorMessage", containsString("keep their previous scores")));
    }
}
