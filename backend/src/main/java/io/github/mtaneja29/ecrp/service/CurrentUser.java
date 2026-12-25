package io.github.mtaneja29.ecrp.service;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Who is logged in, for the log messages and the action history. */
final class CurrentUser {

    private CurrentUser() {
    }

    static String name() {
        Authentication login = SecurityContextHolder.getContext().getAuthentication();
        // nobody is logged in when the code does not run for a web request, as in the database tests
        return login == null ? "system" : login.getName();
    }
}
