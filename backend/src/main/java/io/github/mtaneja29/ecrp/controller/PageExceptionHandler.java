package io.github.mtaneja29.ecrp.controller;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import io.github.mtaneja29.ecrp.service.CustomerNotFoundException;
import io.github.mtaneja29.ecrp.service.DataBusyException;
import io.github.mtaneja29.ecrp.service.MlServiceException;

/**
 * Expected problems on the HTML pages: go back to a page that works and show a message there.
 * Anything else ends up on error.html, and the server logs it.
 */
@ControllerAdvice(assignableTypes = {DashboardController.class, UploadController.class})
public class PageExceptionHandler {

    @ExceptionHandler({CustomerNotFoundException.class, DataBusyException.class})
    public String handleNotFoundOrBusy(RuntimeException exc, RedirectAttributes theRedirectAttributes) {
        theRedirectAttributes.addFlashAttribute("errorMessage", exc.getMessage());
        return "redirect:/dashboard";
    }

    // e.g. /dashboard?page=abc
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public String handleBadLink(RedirectAttributes theRedirectAttributes) {
        theRedirectAttributes.addFlashAttribute("errorMessage", "That link is not valid.");
        return "redirect:/dashboard";
    }

    @ExceptionHandler(MlServiceException.class)
    public String handleScanFailed(MlServiceException exc, RedirectAttributes theRedirectAttributes) {
        theRedirectAttributes.addFlashAttribute("errorMessage",
                "Scoring did not finish. Customers that were not reached keep their previous scores. "
                + "Reason: " + exc.getMessage());
        return "redirect:/dashboard";
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public String handleFileTooLarge(RedirectAttributes theRedirectAttributes) {
        theRedirectAttributes.addFlashAttribute("errorMessage", "That file is too large to upload.");
        return "redirect:/upload";
    }
}
