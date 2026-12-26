package io.github.mtaneja29.ecrp.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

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
import io.github.mtaneja29.ecrp.entity.Role;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.ScanService;
import io.github.mtaneja29.ecrp.service.UploadService;

/** Who may do what. Uses the real security rules; the services are mocks. */
@WebMvcTest
@Import({SecurityConfig.class, ApiSecurityErrors.class}) // otherwise Spring Boot's own rules are tested
class AccessTest {

    private static final String WHO_MAY_DO_WHAT = """
            GET /api/me                            | ADMIN AGENT DEMO
            GET /api/customers                     | ADMIN AGENT DEMO
            GET /api/customers/{id}                | ADMIN AGENT DEMO
            GET /api/chart                         | ADMIN AGENT DEMO
            POST /api/customers/{id}/unflag        | ADMIN AGENT DEMO
            POST /api/customers/{id}/undo-unflag   | ADMIN AGENT DEMO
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
        mockMvc.perform(request(action).with(csrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(header().doesNotExist("Location"));
    }

    @Test
    void everyEndpointIsInTheTable() {
        List<String> table = WHO_MAY_DO_WHAT.lines().map(line -> line.split("\\|")[0].strip()).toList();
        // " /error" is Spring Boot's own and has no method, hence the space
        List<String> openToEveryone = List.of("GET /api/demo", " /error");

        List<String> endpoints = handlerMapping.getHandlerMethods().entrySet().stream()
                // the website's pages; the tests below check them
                .filter(entry -> entry.getValue().getBeanType() != PageController.class)
                .map(entry -> entry.getKey())
                .map(endpoint -> endpoint.getMethodsCondition() + " " + endpoint.getPathPatternsCondition())
                .map(endpoint -> endpoint.replaceAll("[\\[\\]]", "")) // "[GET] [/api/me]" -> "GET /api/me"
                .filter(endpoint -> !openToEveryone.contains(endpoint))
                .toList();

        assertThat(endpoints).containsExactlyInAnyOrderElementsOf(table);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/login", "/upload", "/customers/7", "/no-such-page"})
    void pageAddressesShowTheWebsiteWithoutLogin(String url) throws Exception {
        mockMvc.perform(get(url)).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
    }

    @Test
    void demoLoginNeedsNoLogin() throws Exception {
        mockMvc.perform(get("/api/demo")).andExpect(status().isNoContent());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/swagger-ui", "/swagger-ui.html", "/swagger-ui/index.html", "/v3/api-docs",
            "/v3/api-docs.yaml", "/v3/api-docs/swagger-config", "/webjars/swagger-ui/index.html"})
    void swaggerSendsVisitorsToTheLoginPage(String url) throws Exception {
        mockMvc.perform(get(url)).andExpect(redirectedUrl("/login"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/login", "/logout", "/upload", "/no-such-page"})
    void outsideTheApiNothingCanBeSentNotEvenByAnAdmin(String url) throws Exception {
        mockMvc.perform(post(url).with(csrf()).with(user("asha").roles("ADMIN"))).andExpect(status().isForbidden());
    }

    // these are not pages, so they must not show the website
    @ParameterizedTest
    @ValueSource(strings = {"/api", "/api/no-such-thing", "/swagger-ui", "/v3/no-such-thing", "/no-such-picture.png"})
    void unknownAddressThatIsNotAPageIs404(String url) throws Exception {
        mockMvc.perform(get(url).with(user("asha").roles("ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(forwardedUrl(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api", "/api/no-such-thing"})
    void unknownApiAddressIs401WithoutLogin(String url) throws Exception {
        mockMvc.perform(get(url))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType("application/problem+json"));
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
    @ValueSource(strings = {"/api/scan", "/api/customers/7/undo-unflag", "/api/login", "/api/logout"})
    void requestWithoutACsrfTokenIsRefused(String url) throws Exception {
        mockMvc.perform(post(url).with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
    }

    // fills in {id} with 7 and adds a file, for the actions that need them
    private AbstractMockHttpServletRequestBuilder<?> request(String action) {
        String[] methodAndPath = action.split(" ");
        return multipart(HttpMethod.valueOf(methodAndPath[0]), methodAndPath[1], 7).file(TestCsv.file("any"));
    }
}
