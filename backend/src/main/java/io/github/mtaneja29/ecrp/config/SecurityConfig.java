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
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;

/**
 * Who may do what. The first list is for the API, which has all the data and refuses with JSON. The second
 * is for everything else: the website's files and the Swagger UI. In each list the first match decides.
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
                .requestMatchers(HttpMethod.GET, "/api/demo").permitAll()
                .requestMatchers(HttpMethod.GET).authenticated()
                .requestMatchers("/api/customers/*/unflag", "/api/customers/*/undo-unflag").authenticated()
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
        // spa = the token is also put in a cookie that JavaScript can read, so the website, Swagger and
        // scripts can send it back in a header
        http.csrf(csrf -> csrf.spa());
        http.requestCache(cache -> cache.disable());
        return http.build();
    }

    @Bean
    public SecurityFilterChain pageSecurity(HttpSecurity http) {
        http.authorizeHttpRequests(rules -> rules
                // Swagger UI and the API's description; /webjars has a second copy of Swagger's files
                .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/**", "/webjars/**").authenticated()
                // the website's files, the same for everyone and without any data, and Spring Boot's error answers
                .requestMatchers(HttpMethod.GET).permitAll()
                // the same without the content; uptime checks ask this way
                .requestMatchers(HttpMethod.HEAD).permitAll()
                .anyRequest().denyAll());
        // a visitor without a login goes to the website's login page, which logs in through the API
        http.exceptionHandling(errors -> errors
                .authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/login")));
        // otherwise Spring Security would also answer /logout; the website uses /api/logout
        http.logout(logout -> logout.disable());
        http.csrf(csrf -> csrf.spa());
        // don't remember the address a visitor was refused: it costs a session for every such visit
        http.requestCache(cache -> cache.disable());
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
