package io.github.mtaneja29.ecrp.config;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import io.github.mtaneja29.ecrp.entity.Role;

/** Makes the login accounts match the passwords in application.properties, every time the app starts. */
@Component
public class AccountSetup implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AccountSetup.class);

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final String adminPassword;
    private final String agentPassword;
    private final String demoPassword;

    // the ":" means a missing password counts as a blank one
    @Autowired
    public AccountSetup(JdbcTemplate theJdbcTemplate,
                        PasswordEncoder thePasswordEncoder,
                        @Value("${ecrp.admin-password:}") String theAdminPassword,
                        @Value("${ecrp.agent-password:}") String theAgentPassword,
                        @Value("${ecrp.demo-password:}") String theDemoPassword) {
        jdbcTemplate = theJdbcTemplate;
        passwordEncoder = thePasswordEncoder;
        adminPassword = theAdminPassword;
        agentPassword = theAgentPassword;
        demoPassword = theDemoPassword;

        // GET /api/demo shows the demo password to everyone, so never start with a shared one
        if (!demoPassword.isBlank() && (demoPassword.equals(adminPassword) || demoPassword.equals(agentPassword))) {
            throw new IllegalStateException(
                    "ecrp.demo-password is public, so it must differ from the admin and agent passwords");
        }
    }

    @Override
    public void run(String... args) {
        setUp("admin", adminPassword, Role.ADMIN);
        setUp("agent", agentPassword, Role.AGENT);
        setUp("demo", demoPassword, Role.DEMO);
    }

    private void setUp(String username, String password, Role role) {
        if (password.isBlank()) {
            jdbcTemplate.update("DELETE FROM users WHERE username = ?", username);
            log.info("No password set for {}, so that account does not exist", username);
        }
        else if (!isUpToDate(username, password, role)) {
            // REPLACE = insert the row, or overwrite the one with the same username
            jdbcTemplate.update("REPLACE INTO users (username, password_hash, role) VALUES (?, ?, ?)",
                    username, passwordEncoder.encode(password), role.name());
            log.info("Account {} created or updated", username);
        }
    }

    // a hash can't be turned back into the password, so ask the encoder whether they belong together
    private boolean isUpToDate(String username, String password, Role role) {
        List<String> hashes = jdbcTemplate.queryForList(
                "SELECT password_hash FROM users WHERE username = ? AND role = ?",
                String.class, username, role.name());
        return !hashes.isEmpty() && passwordEncoder.matches(password, hashes.getFirst());
    }
}
