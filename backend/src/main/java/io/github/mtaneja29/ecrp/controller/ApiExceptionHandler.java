package io.github.mtaneja29.ecrp.controller;

import java.util.Arrays;

import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import io.github.mtaneja29.ecrp.service.CustomerNotFoundException;
import io.github.mtaneja29.ecrp.service.DataBusyException;
import io.github.mtaneja29.ecrp.service.MlServiceException;
import io.github.mtaneja29.ecrp.service.MlServiceUnreachableException;

/**
 * Turns the errors of the JSON API into a status code and a "detail" message.
 * The parent class does the same for Spring's own errors, such as a missing or too large file.
 */
@RestControllerAdvice(assignableTypes = RestApiController.class)
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    // a file we can't use; the message says why
    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleBadFile(IllegalArgumentException exc) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exc.getMessage());
    }

    // e.g. ?band=banana, ?page=abc or /customers/abc
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleBadValue(MethodArgumentTypeMismatchException exc) {
        String detail = "Invalid value for " + exc.getName();
        if (exc.getRequiredType().isEnum()) {
            detail += " (allowed: " + Arrays.toString(exc.getRequiredType().getEnumConstants()) + ")";
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    }

    // the request itself is damaged, e.g. an upload that stops half-way
    @ExceptionHandler({InvalidParameterException.class, MultipartException.class})
    public ProblemDetail handleUnreadableRequest(Exception exc) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "The request can't be read.");
    }

    @ExceptionHandler(CustomerNotFoundException.class)
    public ProblemDetail handleNotFound(CustomerNotFoundException exc) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exc.getMessage());
    }

    @ExceptionHandler(DataBusyException.class)
    public ProblemDetail handleBusy(DataBusyException exc) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exc.getMessage());
    }

    @ExceptionHandler(MlServiceUnreachableException.class)
    public ProblemDetail handleMlServiceUnreachable(MlServiceUnreachableException exc) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, exc.getMessage());
    }

    // the ML service answered, but we can't use the answer
    @ExceptionHandler(MlServiceException.class)
    public ProblemDetail handleMlServiceError(MlServiceException exc) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, exc.getMessage());
    }

    // anything we did not expect: the details go to the log, never to the caller
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception exc) {
        log.error("Unexpected error in the API", exc);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Something went wrong. The problem has been logged.");
    }
}
