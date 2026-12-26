package io.github.mtaneja29.ecrp.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.HttpCookie;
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
import io.github.mtaneja29.ecrp.config.WebsiteFilesConfig;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.ScanService;
import io.github.mtaneja29.ecrp.service.UploadService;

/**
 * What only shows up on a real server: MockMvc skips Tomcat, forwards and error answers.
 * Runs without a database.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
        classes = RealServerTest.WebOnly.class,
        properties = "spring.servlet.multipart.max-file-size=1KB")
class RealServerTest {

    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @Import({SecurityConfig.class, ApiSecurityErrors.class, RestApiController.class, PageController.class,
            ApiExceptionHandler.class, WebsiteFilesConfig.class})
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

    // otherwise anyone could fill the server's memory with sessions, without having an account
    @ParameterizedTest
    @ValueSource(strings = {"/", "/login", "/swagger-ui/index.html", "/api/customers"})
    void visitorWithoutLoginGetsNoSession(String url) throws Exception {
        assertThat(send(request(url)).headers().allValues("Set-Cookie"))
                .noneMatch(cookie -> cookie.startsWith("JSESSIONID"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/index.html", "/login", "/upload", "/customers/7", "/no-such-page"})
    void everyPageAddressGetsTheWebsite(String url) throws Exception {
        HttpResponse<String> response = send(request(url));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("text/html");
        assertThat(response.body()).contains("<title>Test page</title>"); // src/test/resources/static/index.html
    }

    @Test
    void uptimeCheckWithoutContentWorks() throws Exception {
        HttpResponse<String> response = send(request("/login").method("HEAD", BodyPublishers.noBody()));

        assertThat(response.statusCode()).isEqualTo(200);
    }

    @Test
    void browsersKeepTheScriptsButAskForThePageEveryTime() throws Exception {
        assertThat(cacheControl("/assets/test.js")).contains("max-age=31536000");
        assertThat(cacheControl("/")).contains("no-store");
        assertThat(cacheControl("/customers/7")).contains("no-store");
    }

    private String cacheControl(String url) throws Exception {
        HttpResponse<String> response = send(request(url));
        assertThat(response.statusCode()).isEqualTo(200);
        return response.headers().firstValue("Cache-Control").orElseThrow();
    }

    @Test
    void unknownApiAddressIsJsonAndNotThePage() throws Exception {
        HttpResponse<String> withoutLogin = send(request("/api/no-such-thing"));
        HttpResponse<String> withLogin = send(request("/api/no-such-thing").header("Cookie", login("demo")));

        assertThat(withoutLogin.statusCode()).isEqualTo(401);
        assertThat(withoutLogin.body()).contains("\"status\":401");
        assertThat(withLogin.statusCode()).isEqualTo(404);
        assertThat(withLogin.body()).contains("\"status\":404");
    }

    @Test
    void refusedPostOutsideTheApiSaysWhy() throws Exception {
        HttpResponse<String> response = send(withToken(request("/upload"), login("admin"))
                .POST(BodyPublishers.noBody()));

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).contains("\"error\":\"Forbidden\"");
    }

    // the way a site in the browser uses the API; the CookieManager keeps the cookies as a browser does
    @Test
    void siteLogsInAndOutThroughTheApi() throws Exception {
        CookieManager cookies = new CookieManager();
        HttpClient browser = HttpClient.newBuilder().cookieHandler(cookies).build();

        // the first refused request already brings the token for the login
        assertThat(send(browser, request("/api/me")).statusCode()).isEqualTo(401);
        String tokenBeforeLogin = token(cookies);

        HttpResponse<String> wrongPassword = send(browser, apiLogin("demo", "wrong", cookies));
        assertThat(wrongPassword.statusCode()).isEqualTo(401);
        assertThat(wrongPassword.body()).contains("\"detail\":\"Wrong username or password.\"");
        assertThat(cookie(cookies, "JSESSIONID")).isNull();

        HttpResponse<String> login = send(browser, apiLogin("demo", "test", cookies));
        assertThat(login.statusCode()).isEqualTo(204);
        assertThat(token(cookies)).isNotEqualTo(tokenBeforeLogin);
        assertThat(send(browser, request("/api/me")).body()).isEqualTo("{\"username\":\"demo\",\"role\":\"DEMO\"}");
        assertThat(send(browser, apiPost("/api/customers/7/unflag", cookies)).statusCode()).isEqualTo(204);
        assertThat(send(browser, apiPost("/api/customers/7/undo-unflag", cookies)).statusCode()).isEqualTo(204);

        // logging in again, as another user, must not keep the old session id
        String oldSession = cookie(cookies, "JSESSIONID").getValue();
        assertThat(send(browser, apiLogin("admin", "test", cookies)).statusCode()).isEqualTo(204);
        assertThat(cookie(cookies, "JSESSIONID").getValue()).isNotEqualTo(oldSession);
        assertThat(send(browser, request("/api/me")).body()).contains("ADMIN");

        assertThat(send(browser, apiPost("/api/logout", cookies)).statusCode()).isEqualTo(204);
        // the logout deletes the token too; the next request brings a new one
        assertThat(cookie(cookies, "XSRF-TOKEN")).isNull();
        assertThat(send(browser, request("/api/me")).statusCode()).isEqualTo(401);
        // logging out twice is harmless
        assertThat(send(browser, apiPost("/api/logout", cookies)).statusCode()).isEqualTo(204);
    }

    @Test
    void swaggerWorksAfterALoginAndSendsTheToken() throws Exception {
        String demo = login("demo");

        assertThat(send(request("/v3/api-docs").header("Cookie", demo)).body()).contains("/api/customers");
        assertThat(send(request("/swagger-ui/swagger-initializer.js").header("Cookie", demo)).body())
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

    private HttpRequest.Builder apiLogin(String username, String password, CookieManager cookies) {
        return apiPost("/api/login", cookies)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString("username=" + username + "&password=" + password));
    }

    private HttpRequest.Builder apiPost(String path, CookieManager cookies) {
        return request(path).header("X-XSRF-TOKEN", token(cookies)).POST(BodyPublishers.noBody());
    }

    // the token as JavaScript sees it: an HttpOnly cookie would be hidden from it
    private String token(CookieManager cookies) {
        HttpCookie token = cookie(cookies, "XSRF-TOKEN");
        assertThat(token.isHttpOnly()).isFalse();
        return token.getValue();
    }

    private HttpCookie cookie(CookieManager cookies, String name) {
        return cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals(name)).findFirst().orElse(null);
    }

    // returns the session cookie
    private String login(String username) throws Exception {
        HttpResponse<String> response = send(withToken(request("/api/login"), "")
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
        return send(HttpClient.newHttpClient(), request);
    }

    private HttpResponse<String> send(HttpClient client, HttpRequest.Builder request) throws Exception {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
