package io.github.mtaneja29.ecrp.config;

import javax.sql.DataSource;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.JdbcUserDetailsManager;

/**
 * Tells Spring Security how to find an account in our users table.
 * Separate from SecurityConfig, so tests of the rules need no database.
 */
@Configuration
public class UserConfig {

    @Bean
    public UserDetailsService userDetailsService(DataSource theDataSource) {
        JdbcUserDetailsManager users = new JdbcUserDetailsManager(theDataSource);
        // the third column is Spring's "enabled" switch; our accounts are always on
        users.setUsersByUsernameQuery("SELECT username, password_hash, TRUE FROM users WHERE username = ?");
        users.setAuthoritiesByUsernameQuery("SELECT username, role FROM users WHERE username = ?");
        // hasRole("ADMIN") looks for "ROLE_ADMIN"
        users.setRolePrefix("ROLE_");
        return users;
    }
}
