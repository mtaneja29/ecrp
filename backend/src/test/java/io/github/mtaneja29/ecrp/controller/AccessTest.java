package io.github.mtaneja29.ecrp.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import io.github.mtaneja29.ecrp.TestCsv;
import io.github.mtaneja29.ecrp.config.ApiSecurityErrors;
import io.github.mtaneja29.ecrp.config.SecurityConfig;
import io.github.mtaneja29.ecrp.dao.CustomerRepository;
import io.github.mtaneja29.ecrp.dto.BandCount;
import io.github.mtaneja29.ecrp.dto.BandFilter;
import io.github.mtaneja29.ecrp.dto.CustomerDetails;
import io.github.mtaneja29.ecrp.dto.CustomerReview;
import io.github.mtaneja29.ecrp.dto.DashboardCounts;
import io.github.mtaneja29.ecrp.dto.DashboardView;
import io.github.mtaneja29.ecrp.dto.PredictionDetails;
import io.github.mtaneja29.ecrp.dto.UploadReceipt;
import io.github.mtaneja29.ecrp.entity.Customer;
import io.github.mtaneja29.ecrp.entity.PredictionResult;
import io.github.mtaneja29.ecrp.entity.RiskBand;
import io.github.mtaneja29.ecrp.entity.Role;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.ScanService;
import io.github.mtaneja29.ecrp.service.UploadService;

/** Who may do what, on the pages and in the API. Uses the real security rules; the services are mocks. */
@WebMvcTest
@Import({SecurityConfig.class, ApiSecurityErrors.class}) // otherwise Spring Boot's own rules are tested
class AccessTest {

    private static final String WHO_MAY_DO_WHAT = """
            GET /                                  | ADMIN AGENT DEMO
            GET /dashboard                         | ADMIN AGENT DEMO
            GET /dashboard/customer/{id}           | ADMIN AGENT DEMO
            POST /dashboard/customer/{id}/unflag   | ADMIN AGENT DEMO
            POST /dashboard/scan                   | ADMIN AGENT
            POST /dashboard/clear                  | ADMIN
            GET /upload                            | ADMIN
            POST /upload                           | ADMIN
            GET /api/me                            | ADMIN AGENT DEMO
            GET /api/customers                     | ADMIN AGENT DEMO
            GET /api/customers/{id}                | ADMIN AGENT DEMO
            POST /api/customers/{id}/unflag        | ADMIN AGENT DEMO
            POST /api/scan                         | ADMIN AGENT
            DELETE /api/customers                  | ADMIN
            POST /api/upload                       | ADMIN
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @MockitoBean
    private UploadService uploadService;

    @MockitoBean
    private ScanService scanService;

    @MockitoBean
    private DashboardService dashboardService;

    @MockitoBean
    private CustomerRepository customerRepository;

    @BeforeEach
    void everyActionWorks() {
        BandCount none = new BandCount(0, 0, BigDecimal.ZERO);
        when(dashboardService.getDashboard(any(), anyInt())).thenReturn(new DashboardView(
                new DashboardCounts(0, none, none, none, none), BandFilter.HIGH, 0, 0, List.of()));
        PredictionResult prediction = new PredictionResult();
        prediction.setChurnProbability(0.9);
        prediction.setRiskBand(RiskBand.HIGH);
        when(dashboardService.getReview(7L)).thenReturn(new CustomerReview(
                CustomerDetails.from(new Customer()), PredictionDetails.from(prediction), List.of(), List.of()));
        when(uploadService.load(any())).thenReturn(new UploadReceipt(1, 1, 0, List.of()));
    }

    @ParameterizedTest(name = "{0} is only for {1}")
    @CsvSource(delimiter = '|', textBlock = WHO_MAY_DO_WHAT)
    void onlyTheRightRolesGetThrough(String action, String allowedRoles) throws Exception {
        for (Role role : Role.values()) {
            int status = mockMvc.perform(request(action).with(csrf()).with(user("asha").roles(role.name())))
                    .andReturn().getResponse().getStatus();

            if (allowedRoles.contains(role.name())) {
                assertThat(status).as("%s as %s", action, role).isLessThan(400);
            }
            else {
                assertThat(status).as("%s as %s", action, role).isEqualTo(403);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = WHO_MAY_DO_WHAT)
    void nothingWorksWithoutLogin(String action, String allowedRoles) throws Exception {
        if (action.contains(" /api/")) {
            mockMvc.perform(request(action).with(csrf()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentType("application/problem+json"))
                    .andExpect(jsonPath("$.status").value(401))
                    .andExpect(header().doesNotExist("Location"));
        }
        else {
            mockMvc.perform(request(action).with(csrf())).andExpect(redirectedUrl("/login"));
        }
    }

    @Test
    void everyEndpointIsInTheTable() {
        List<String> table = WHO_MAY_DO_WHAT.lines().map(line -> line.split("\\|")[0].strip()).toList();
        // " /error" is Spring Boot's own and has no method, hence the space
        List<String> openToEveryone = List.of("GET /login", " /error");

        List<String> endpoints = handlerMapping.getHandlerMethods().keySet().stream()
                .map(endpoint -> endpoint.getMethodsCondition() + " " + endpoint.getPathPatternsCondition())
                .map(endpoint -> endpoint.replaceAll("[\\[\\]]", "")) // "[GET] [/upload]" -> "GET /upload"
                .filter(endpoint -> !openToEveryone.contains(endpoint))
                .toList();

        assertThat(endpoints).containsExactlyInAnyOrderElementsOf(table);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/swagger-ui/index.html", "/v3/api-docs", "/no-such-page"})
    void everythingElseNeedsALoginToo(String url) throws Exception {
        mockMvc.perform(get(url)).andExpect(redirectedUrl("/login"));
    }

    @Test
    void apiSaysNotAllowedAsJson() throws Exception {
        mockMvc.perform(post("/api/scan").with(csrf()).with(user("demo").roles("DEMO")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.detail").value("Your account is not allowed to do this."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/dashboard/clear", "/api/scan", "/logout", "/api/login", "/api/logout"})
    void requestWithoutACsrfTokenIsRefused(String url) throws Exception {
        mockMvc.perform(post(url).with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
    }

    // a form written with action= instead of th:action= has no token, so its button would always fail
    @ParameterizedTest
    @ValueSource(strings = {"/login", "/upload", "/dashboard", "/dashboard/customer/7"})
    void everyFormCarriesACsrfToken(String url) throws Exception {
        String page = open(url, "ADMIN");

        assertThat(page).contains("<form");
        assertThat(page.split("<form")).hasSameSizeAs(page.split("name=\"_csrf\""));
    }

    @ParameterizedTest
    @CsvSource({"ADMIN, true, true", "AGENT, true, false", "DEMO, false, false"})
    void buttonsARoleCannotUseAreHidden(String role, boolean mayScan, boolean mayChangeData) throws Exception {
        String page = open("/dashboard", role);

        assertThat(page.contains("action=\"/dashboard/scan\"")).isEqualTo(mayScan);
        assertThat(page.contains("action=\"/dashboard/clear\"")).isEqualTo(mayChangeData);
        assertThat(page.contains("href=\"/upload\"")).isEqualTo(mayChangeData);
        assertThat(page.contains("Ask an admin to upload a file.")).isEqualTo(!mayChangeData);
        assertThat(page).contains("asha", "href=\"/dashboard\"", "action=\"/logout\"");
    }

    @ParameterizedTest
    @CsvSource({"ADMIN, /upload", "AGENT, /dashboard", "DEMO, /dashboard"})
    void withoutCustomersOnlyTheAdminStartsAtTheUploadPage(String role, String firstPage) throws Exception {
        mockMvc.perform(get("/").with(user("asha").roles(role))).andExpect(redirectedUrl(firstPage));
    }

    @Test
    void withCustomersTheAdminStartsAtTheDashboard() throws Exception {
        when(customerRepository.count()).thenReturn(1L);

        mockMvc.perform(get("/").with(user("asha").roles("ADMIN"))).andExpect(redirectedUrl("/dashboard"));
    }

    @Test
    void loginPageOpensWithoutLogin() throws Exception {
        mockMvc.perform(get("/login?error"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Wrong username or password.")));
    }

    private String open(String url, String role) throws Exception {
        return mockMvc.perform(get(url).with(user("asha").roles(role)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    // fills in {id} with 7 and adds a file, for the actions that need them
    private AbstractMockHttpServletRequestBuilder<?> request(String action) {
        String[] methodAndPath = action.split(" ");
        return multipart(HttpMethod.valueOf(methodAndPath[0]), methodAndPath[1], 7).file(TestCsv.file("any"));
    }
}
