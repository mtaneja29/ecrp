package io.github.mtaneja29.ecrp.controller;

import java.util.Arrays;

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
import io.github.mtaneja29.ecrp.dto.LoggedInUser;
import io.github.mtaneja29.ecrp.dto.ScanResult;
import io.github.mtaneja29.ecrp.dto.UploadReceipt;
import io.github.mtaneja29.ecrp.dto.UploadResult;
import io.github.mtaneja29.ecrp.entity.Role;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.DataBusyException;
import io.github.mtaneja29.ecrp.service.MlServiceException;
import io.github.mtaneja29.ecrp.service.ScanService;
import io.github.mtaneja29.ecrp.service.UploadService;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletRequest;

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

    @Operation(summary = "Who is logged in, and with which role",
            description = "401 if nobody is. Spring Security handles POST /api/login and POST /api/logout.")
    @GetMapping("/me")
    public LoggedInUser me(HttpServletRequest theRequest) {
        // every account has exactly one role
        Role role = Arrays.stream(Role.values())
                .filter(candidate -> theRequest.isUserInRole(candidate.name()))
                .findFirst().orElseThrow();
        return new LoggedInUser(theRequest.getRemoteUser(), role);
    }

    @Operation(summary = "Upload a customer CSV, then score every row",
            description = "Replaces the current dataset; a file that can't be used is refused (400, or 413 if it "
                    + "is too large) and changes nothing. 409 if another upload, scan or clear is running. "
                    + "Returns the receipt (received/loaded/skipped). Scoring runs automatically; if it fails "
                    + "the data stays loaded, scoringError says why, and /api/scan can retry.")
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UploadResult upload(@RequestParam("file") MultipartFile theFile) {
        if (theFile.isEmpty()) {
            throw new IllegalArgumentException("No file provided");
        }
        UploadReceipt receipt = uploadService.load(theFile);
        return new UploadResult(receipt, scoreCustomers());
    }

    // the data is already loaded, so a scoring problem must not look like a failed upload.
    // Returns what went wrong, or null
    private String scoreCustomers() {
        try {
            scanService.scanAll();
            return null;
        }
        catch (MlServiceException | DataBusyException exc) {
            return exc.getMessage();
        }
        catch (RuntimeException exc) {
            // the scan service has logged it; its message may show internals, so don't repeat it here
            return "unexpected error";
        }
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

    @Operation(summary = "Get one customer with the prediction, its reasons and the history",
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

    @Operation(summary = "Delete all customer data, predictions and history",
            description = "409 if another upload, scan or clear is running.")
    @DeleteMapping("/customers")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear() {
        dashboardService.clearAll();
    }
}
