package io.github.mtaneja29.ecrp.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import io.github.mtaneja29.ecrp.config.ApiSecurityErrors;
import io.github.mtaneja29.ecrp.config.SecurityConfig;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.ScanService;
import io.github.mtaneja29.ecrp.service.UploadService;

/**
 * What only shows up on a real server: MockMvc skips Tomcat and never opens error.html.
 * Runs without a database.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
        classes = RealServerTest.WebOnly.class,
        properties = "spring.servlet.multipart.max-file-size=1KB")
class RealServerTest {

    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @Import({SecurityConfig.class, ApiSecurityErrors.class, RestApiController.class, UploadController.class,
            ApiExceptionHandler.class})
    static class WebOnly {

        @Bean
        UserDetailsService users(PasswordEncoder passwordEncoder) {
            return new InMemoryUserDetailsManager(
                    User.withUsername("admin").password(passwordEncoder.encode("test")).roles("ADMIN").build(),
                    User.withUsername("demo").password(passwordEncoder.encode("test")).roles("DEMO").build());
        }
    }

    @LocalServerPort
    private int port;

    @MockitoBean
    private UploadService uploadService;

    @MockitoBean
    private ScanService scanService;

    @MockitoBean
    private DashboardService dashboardService;

    @Test
    void tooLargeUploadToTheApiIs413WithTheReason() throws Exception {
        HttpResponse<String> response = send(withToken(tooLargeUpload("/api/upload"), login("admin")));

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.body()).contains("\"detail\":\"Maximum upload size exceeded\"");
    }

    @Test
    void tooLargeUploadOnThePageIs413() throws Exception {
        // the page sends its token inside the form, so Tomcat refuses the file before any controller runs
        HttpResponse<String> response = send(tooLargeUpload("/upload").header("Accept", "text/html")
                .header("Cookie", login("admin")));

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.body()).contains("Something went wrong");
    }

    @Test
    void forbiddenPageSaysSoInsideTheUsualLayout() throws Exception {
        HttpResponse<String> response = send(request("/upload").header("Accept", "text/html")
                .header("Cookie", login("demo")));

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).contains("Not allowed", "Log out");
    }

    // otherwise anyone could fill the server's memory with sessions, without having an account
    @ParameterizedTest
    @ValueSource(strings = {"/dashboard", "/api/customers"})
    void refusedVisitorGetsNoSession(String url) throws Exception {
        assertThat(send(request(url)).headers().allValues("Set-Cookie"))
                .noneMatch(cookie -> cookie.startsWith("JSESSIONID"));
    }

    @Test
    void uploadPageAndSwaggerGetTheirSettings() throws Exception {
        String admin = login("admin");

        assertThat(send(request("/upload").header("Cookie", admin)).body()).contains("data-max-bytes=\"1024\"");
        assertThat(send(request("/swagger-ui/swagger-initializer.js").header("Cookie", admin)).body())
                .contains("X-XSRF-TOKEN");
    }

    @Test
    void damagedRequestsToTheApiAre400() throws Exception {
        String admin = login("admin");
        HttpRequest.Builder badText = request("/api/customers?band=%C0%AF") // not valid UTF-8
                .header("Cookie", admin);
        HttpRequest.Builder uploadWithoutBoundary = withToken(request("/api/upload"), admin)
                .header("Content-Type", "multipart/form-data")
                .POST(BodyPublishers.ofString("anything"));

        assertThat(send(badText).statusCode()).isEqualTo(400);
        assertThat(send(uploadWithoutBoundary).statusCode()).isEqualTo(400);
    }

    // 5 MB, because Tomcat reads up to 2 MB of a refused upload even without max-swallow-size
    private HttpRequest.Builder tooLargeUpload(String path) {
        String body = "--X\r\nContent-Disposition: form-data; name=\"file\"; filename=\"big.csv\"\r\n\r\n"
                + "a".repeat(5_000_000) + "\r\n--X--\r\n";
        return request(path)
                .header("Content-Type", "multipart/form-data; boundary=X")
                .POST(BodyPublishers.ofString(body));
    }

    // returns the session cookie
    private String login(String username) throws Exception {
        HttpResponse<String> response = send(withToken(request("/login"), "")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString("username=" + username + "&password=test")));
        return response.headers().allValues("Set-Cookie").stream()
                .filter(cookie -> cookie.startsWith("JSESSIONID")).findFirst().orElseThrow().split(";")[0];
    }

    // a CSRF token is valid when the cookie and the header carry the same value
    private HttpRequest.Builder withToken(HttpRequest.Builder request, String sessionCookie) {
        return request.header("Cookie", "XSRF-TOKEN=test; " + sessionCookie).header("X-XSRF-TOKEN", "test");
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
