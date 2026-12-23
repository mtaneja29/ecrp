package io.github.mtaneja29.ecrp.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.mtaneja29.ecrp.dto.BandFilter;
import io.github.mtaneja29.ecrp.service.DashboardService;
import io.github.mtaneja29.ecrp.service.ScanService;

/** The dashboard pages. When something goes wrong, PageExceptionHandler decides what the agent sees. */
@Controller
@RequestMapping("/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;
    private final ScanService scanService;

    @Autowired
    public DashboardController(DashboardService theDashboardService,
                               ScanService theScanService) {
        dashboardService = theDashboardService;
        scanService = theScanService;
    }

    @GetMapping
    public String showDashboard(@RequestParam(defaultValue = "HIGH") String band,
                                @RequestParam(defaultValue = "0") int page,
                                Model theModel) {
        theModel.addAttribute("view", dashboardService.getDashboard(toFilter(band), page));
        return "dashboard";
    }

    @PostMapping("/scan")
    public String rescan() {
        scanService.scanAll();
        return "redirect:/dashboard";
    }

    @PostMapping("/clear")
    public String clearAll() {
        dashboardService.clearAll();
        return "redirect:/upload";
    }

    @GetMapping("/customer/{id}")
    public String reviewCustomer(@PathVariable Long id, Model theModel) {
        theModel.addAttribute("review", dashboardService.getReview(id));
        return "customer-review";
    }

    @PostMapping("/customer/{id}/unflag")
    public String unflag(@PathVariable Long id) {
        dashboardService.unflag(id);
        return "redirect:/dashboard";
    }

    // someone may edit the address bar: show the default tab instead of an error
    private BandFilter toFilter(String band) {
        try {
            return BandFilter.valueOf(band);
        }
        catch (IllegalArgumentException exc) {
            return BandFilter.HIGH;
        }
    }
}
