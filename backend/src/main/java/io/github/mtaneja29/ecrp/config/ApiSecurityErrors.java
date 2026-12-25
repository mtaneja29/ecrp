package io.github.mtaneja29.ecrp.config;

import java.io.IOException;
import java.net.URI;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/**
 * The 401 and 403 answers of the JSON API. Spring Security refuses a request before it reaches
 * the controller, so ApiExceptionHandler never sees these; the JSON has the same shape.
 */
@Component
public class ApiSecurityErrors implements AuthenticationEntryPoint, AuthenticationFailureHandler,
        AccessDeniedHandler {

    private final JsonMapper jsonMapper;

    @Autowired
    public ApiSecurityErrors(JsonMapper theJsonMapper) {
        jsonMapper = theJsonMapper;
    }

    // nobody is logged in
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException exc) throws IOException {
        write(request, response, HttpStatus.UNAUTHORIZED, "Please log in first.");
    }

    // a login that failed
    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exc) throws IOException {
        write(request, response, HttpStatus.UNAUTHORIZED, "Wrong username or password.");
    }

    // logged in with the wrong role, or the CSRF token is missing or wrong
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException exc) throws IOException {
        String detail = exc instanceof CsrfException
                ? "The CSRF token is missing or wrong. Send the XSRF-TOKEN cookie's value as an X-XSRF-TOKEN header."
                : "Your account is not allowed to do this.";
        write(request, response, HttpStatus.FORBIDDEN, detail);
    }

    private void write(HttpServletRequest request, HttpServletResponse response,
                       HttpStatus status, String detail) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setInstance(URI.create(request.getRequestURI()));
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        jsonMapper.writeValue(response.getOutputStream(), problem);
    }
}
