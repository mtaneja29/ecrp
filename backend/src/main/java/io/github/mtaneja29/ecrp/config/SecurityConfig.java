package io.github.mtaneja29.ecrp.config;

import static io.github.mtaneja29.ecrp.entity.Role.ADMIN;
import static io.github.mtaneja29.ecrp.entity.Role.AGENT;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;

/**
 * Who may do what. The API and the pages have the same rules but refuse in different ways: the API
 * answers with JSON, the pages with the login page or error.html. In each list the first match decides.
 */
@Configuration
public class SecurityConfig {

    private final ApiSecurityErrors apiSecurityErrors;

    @Autowired
    public SecurityConfig(ApiSecurityErrors theApiSecurityErrors) {
        apiSecurityErrors = theApiSecurityErrors;
    }

    @Bean
    @Order(1) // asked first; it only takes requests that start with /api
    public SecurityFilterChain apiSecurity(HttpSecurity http) {
        http.securityMatcher("/api/**");
        // /api/login and /api/logout are missing here: Spring Security answers them before it checks these rules
        http.authorizeHttpRequests(rules -> rules
                .requestMatchers(HttpMethod.GET).authenticated()
                .requestMatchers("/api/customers/*/unflag").authenticated()
                .requestMatchers("/api/scan").hasAnyRole(ADMIN.name(), AGENT.name())
                // upload, clear, and any other change we forget to list here
                .anyRequest().hasRole(ADMIN.name()));
        // by default a login and a logout answer with a redirect to a page; a script only needs the status
        http.formLogin(login -> login
                .loginProcessingUrl("/api/login")
                .successHandler((request, response, user) -> response.setStatus(HttpStatus.NO_CONTENT.value()))
                .failureHandler(apiSecurityErrors));
        http.logout(logout -> logout
                .logoutUrl("/api/logout")
                .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)));
        // this also stops Spring from adding its own login page to the API
        http.exceptionHandling(errors -> errors
                .authenticationEntryPoint(apiSecurityErrors)
                .accessDeniedHandler(apiSecurityErrors));
        // spa = the token is also put in a cookie that JavaScript can read, so Swagger and scripts can
        // send it back in a header; our own forms send it in a hidden field
        http.csrf(csrf -> csrf.spa());
        http.requestCache(cache -> cache.disable());
        return http.build();
    }

    @Bean
    public SecurityFilterChain pageSecurity(HttpSecurity http) {
        http.authorizeHttpRequests(rules -> rules
                .requestMatchers("/login", "/error").permitAll()
                .requestMatchers("/upload").hasRole(ADMIN.name())
                .requestMatchers(HttpMethod.GET).authenticated()
                .requestMatchers("/dashboard/customer/*/unflag").authenticated()
                .requestMatchers("/dashboard/scan").hasAnyRole(ADMIN.name(), AGENT.name())
                // clear, and any other change we forget to list here
                .anyRequest().hasRole(ADMIN.name()));
        http.formLogin(login -> login.loginPage("/login"));
        http.csrf(csrf -> csrf.spa());
        // don't remember the address a visitor was refused: it costs a session for every such visit.
        // After the login everybody starts at the home page
        http.requestCache(cache -> cache.disable());
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
