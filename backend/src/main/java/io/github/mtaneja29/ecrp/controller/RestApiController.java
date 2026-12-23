package io.github.mtaneja29.ecrp.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import io.github.mtaneja29.ecrp.dto.BandFilter;
import io.github.mtaneja29.ecrp.dto.CustomerReview;
import io.github.mtaneja29.ecrp.dto.DashboardView;
import io.github.mtaneja29.ecrp.dto.ScanResult;
import io.github.mtaneja29.ecrp.dto.UploadReceipt;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.ScanService;
import io.github.mtaneja29.ecrp.service.UploadService;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * JSON REST API mirroring the app's operations, for external consumers
 * and for the Swagger UI. The Thymeleaf pages are the human UI; this is
 * the machine-facing equivalent. ApiExceptionHandler turns errors into JSON.
 */
@RestController
@RequestMapping("/api")
@Tag(name = "ECRP API", description = "Customer churn scoring and retention workflow")
@OpenAPIDefinition(info = @Info(title = "ECRP API", version = "1.0",
        description = "Upload customer data, score churn risk, and work the at-risk list."))
public class RestApiController {

    private final UploadService uploadService;
    private final ScanService scanService;
    private final DashboardService dashboardService;

    @Autowired
    public RestApiController(UploadService theUploadService,
                             ScanService theScanService,
                             DashboardService theDashboardService) {
        uploadService = theUploadService;
        scanService = theScanService;
        dashboardService = theDashboardService;
    }

    @Operation(summary = "Upload a customer CSV, then score every row",
            description = "Replaces the current dataset; a file that can't be used is refused (400, or 413 if it "
                    + "is too large) and changes nothing. 409 if another upload, scan or clear is running. "
                    + "Returns the receipt (received/loaded/skipped). Scoring runs automatically; if the ML "
                    + "service is down the data still loads and can be scored later via /api/scan.")
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UploadReceipt upload(@RequestParam("file") MultipartFile theFile) {
        if (theFile.isEmpty()) {
            throw new IllegalArgumentException("No file provided");
        }
        UploadReceipt receipt = uploadService.load(theFile);
        try {
            scanService.scanAll();
        }
        catch (RuntimeException ignored) {
            // the data is already loaded, so a scoring problem must not look like a failed upload.
            // The scan service logs failed scans, and /api/scan can retry.
        }
        return receipt;
    }

    @Operation(summary = "List scored customers by risk band, paginated",
            description = "20 per page, highest churn risk first. Also returns the summary counts. "
                    + "400 if the band is unknown or the page is not a number. "
                    + "A page past the end returns the last page.")
    @GetMapping("/customers")
    public DashboardView customers(@RequestParam(defaultValue = "HIGH") BandFilter band,
                                   @RequestParam(defaultValue = "0") int page) {
        return dashboardService.getDashboard(band, page);
    }

    @Operation(summary = "Get one customer with prediction and the reasons it was flagged",
            description = "404 if the customer does not exist or has not been scored.")
    @GetMapping("/customers/{id}")
    public CustomerReview customer(@PathVariable Long id) {
        return dashboardService.getReview(id);
    }

    @Operation(summary = "Re-run churn predictions for all loaded customers",
            description = "Returns the number of customers scored. Agents' decisions are kept. 503 if the ML "
                    + "service is unreachable, 502 if its answer can't be used, 409 if another upload, scan or "
                    + "clear is running.")
    @PostMapping("/scan")
    public ScanResult scan() {
        return new ScanResult(scanService.scanAll());
    }

    @Operation(summary = "Mark a customer as handled (unflagged)",
            description = "404 if the customer does not exist or has not been scored, 409 if an upload is running.")
    @PostMapping("/customers/{id}/unflag")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unflag(@PathVariable Long id) {
        dashboardService.unflag(id);
    }

    @Operation(summary = "Delete all customer data and predictions",
            description = "409 if another upload, scan or clear is running.")
    @DeleteMapping("/customers")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear() {
        dashboardService.clearAll();
    }
}
