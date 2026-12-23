package io.github.mtaneja29.ecrp.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import io.github.mtaneja29.ecrp.service.DataBusyException;
import io.github.mtaneja29.ecrp.service.MlServiceException;
import io.github.mtaneja29.ecrp.service.ScanService;
import io.github.mtaneja29.ecrp.service.UploadService;

/** The upload page. It shows upload problems itself; PageExceptionHandler handles a file that is too large. */
@Controller
@RequestMapping("/upload")
public class UploadController {

    private final UploadService uploadService;
    private final ScanService scanService;

    @Autowired
    public UploadController(UploadService theUploadService, ScanService theScanService) {
        uploadService = theUploadService;
        scanService = theScanService;
    }

    @GetMapping
    public String showUploadPage() {
        return "upload";
    }

    @PostMapping
    public String handleUpload(@RequestParam("file") MultipartFile theFile, Model theModel) {
        if (theFile.isEmpty()) {
            theModel.addAttribute("errorMessage", "Please choose a CSV file first.");
            return "upload";
        }
        try {
            theModel.addAttribute("receipt", uploadService.load(theFile));
        }
        catch (DataBusyException exc) {
            theModel.addAttribute("errorMessage", exc.getMessage());
            return "upload";
        }
        catch (IllegalArgumentException exc) {
            theModel.addAttribute("errorMessage",
                    "Upload failed, and your existing data was not changed: " + exc.getMessage());
            return "upload";
        }
        scoreCustomers(theModel);
        return "upload";
    }

    // the customers are already saved, so a scoring problem is only a warning
    private void scoreCustomers(Model theModel) {
        try {
            int scored = scanService.scanAll();
            theModel.addAttribute("scanMessage", "Scored " + scored + " customers - see the dashboard.");
        }
        catch (MlServiceException | DataBusyException exc) {
            addScanWarning(theModel, exc.getMessage());
        }
        catch (RuntimeException exc) {
            // the scan service has logged it; its message may show internals, so don't repeat it here
            addScanWarning(theModel, "unexpected error.");
        }
    }

    private void addScanWarning(Model theModel, String reason) {
        theModel.addAttribute("scanWarning", "Data loaded, but scoring failed: " + reason
                + " Use 'Re-run predictions' on the dashboard to retry.");
    }
}
