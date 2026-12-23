package io.github.mtaneja29.ecrp.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.ScanService;
import io.github.mtaneja29.ecrp.service.UploadService;

/**
 * Requests that Tomcat itself refuses. MockMvc skips Tomcat, so this test starts a real server
 * (without a database).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
        classes = TomcatErrorsTest.WebOnly.class,
        properties = "spring.servlet.multipart.max-file-size=1KB")
class TomcatErrorsTest {

    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @Import({RestApiController.class, UploadController.class,
            ApiExceptionHandler.class, PageExceptionHandler.class})
    static class WebOnly {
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
        HttpResponse<String> response = send(tooLargeUpload("/api/upload"));

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.body()).contains("\"detail\":\"Maximum upload size exceeded\"");
    }

    @Test
    void tooLargeUploadOnThePageGoesBackToTheUploadForm() throws Exception {
        HttpResponse<String> response = send(tooLargeUpload("/upload"));

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location").orElseThrow()).contains("/upload");
    }

    @Test
    void damagedRequestsToTheApiAre400() throws Exception {
        HttpRequest badText = request("/api/customers?band=%C0%AF").build(); // not valid UTF-8
        HttpRequest uploadWithoutBoundary = request("/api/upload")
                .header("Content-Type", "multipart/form-data")
                .POST(BodyPublishers.ofString("anything"))
                .build();

        assertThat(send(badText).statusCode()).isEqualTo(400);
        assertThat(send(uploadWithoutBoundary).statusCode()).isEqualTo(400);
    }

    // 5 MB, because Tomcat reads up to 2 MB of a refused upload even without max-swallow-size
    private HttpRequest tooLargeUpload(String path) {
        String body = "--X\r\nContent-Disposition: form-data; name=\"file\"; filename=\"big.csv\"\r\n\r\n"
                + "a".repeat(5_000_000) + "\r\n--X--\r\n";
        return request(path)
                .header("Content-Type", "multipart/form-data; boundary=X")
                .POST(BodyPublishers.ofString(body))
                .build();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }
}
