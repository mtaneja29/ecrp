package io.github.mtaneja29.ecrp.database;

import static io.github.mtaneja29.ecrp.TestCsv.HEADER;
import static io.github.mtaneja29.ecrp.TestCsv.file;
import static io.github.mtaneja29.ecrp.TestCsv.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import io.github.mtaneja29.ecrp.config.AccountSetup;

/** Logging in and out, with the real users table. */
@EnabledIfEnvironmentVariable(named = "ECRP_DB_TESTS", matches = "true")
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "ecrp.admin-password=admin-test",
        "ecrp.agent-password=agent-test",
        "ecrp.demo-password=demo-test"})
class LoginDatabaseTest extends DatabaseTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountSetup accountSetup;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void startWithTheThreeAccounts() {
        accountSetup.run(); // the tests below change the accounts
    }

    @ParameterizedTest
    @CsvSource({"admin, admin-test, ADMIN", "agent, agent-test, AGENT", "demo, demo-test, DEMO"})
    void rightPasswordLogsInWithTheRoleOfTheAccount(String username, String password, String role) throws Exception {
        mockMvc.perform(formLogin().user(username).password(password))
                .andExpect(authenticated().withUsername(username).withRoles(role));
    }

    @ParameterizedTest
    @CsvSource({"admin, demo-test", "nobody, admin-test"})
    void wrongPasswordAndUnknownUserGetTheSameAnswer(String username, String password) throws Exception {
        mockMvc.perform(formLogin().user(username).password(password))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    void apiLoginUsesTheSameAccounts() throws Exception {
        MockHttpSession session = (MockHttpSession) mockMvc
                .perform(formLogin("/api/login").user("agent").password("agent-test"))
                .andExpect(status().isNoContent())
                .andReturn().getRequest().getSession();

        mockMvc.perform(get("/api/me").session(session))
                .andExpect(jsonPath("$.username").value("agent"))
                .andExpect(jsonPath("$.role").value("AGENT"));
    }

    @Test
    void loginAlwaysStartsAtTheHomePage() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get("/dashboard").session(session)).andExpect(redirectedUrl("/login"));

        mockMvc.perform(post("/login").session(session).with(csrf())
                .param("username", "demo").param("password", "demo-test"))
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        MockHttpSession session = login("agent", "agent-test");
        mockMvc.perform(get("/dashboard").session(session)).andExpect(status().isOk());

        mockMvc.perform(post("/logout").session(session).with(csrf())).andExpect(redirectedUrl("/login?logout"));

        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void passwordsAreStoredAsBcryptHashesOnly() {
        assertThat(jdbc.queryForList("SELECT * FROM users")).hasSize(3)
                .allSatisfy(user -> assertThat(user.toString()).contains("$2a$").doesNotContain("-test"));
    }

    @Test
    void afterARestartOnlyTheNewPasswordWorks() throws Exception {
        restartWithPasswords("changed", "agent-test", "demo-test");

        mockMvc.perform(formLogin().user("admin").password("admin-test")).andExpect(unauthenticated());
        mockMvc.perform(formLogin().user("admin").password("changed")).andExpect(authenticated());
    }

    @Test
    void blankPasswordMeansNoAccountEvenIfThereWasOneBefore() throws Exception {
        restartWithPasswords("admin-test", "agent-test", "");

        mockMvc.perform(formLogin().user("demo").password("demo-test")).andExpect(unauthenticated());
        assertThat(count("users")).isEqualTo(2);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void logSaysWhoDidIt(CapturedOutput output) throws Exception {
        MockHttpSession session = login("admin", "admin-test");
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");

        mockMvc.perform(post("/dashboard/customer/{id}/unflag", asha).session(session).with(csrf()));
        mockMvc.perform(post("/dashboard/clear").session(session).with(csrf()));
        mockMvc.perform(post("/dashboard/scan").session(session).with(csrf())); // no customers, so no ML service needed
        mockMvc.perform(multipart("/upload").file(file(HEADER + row("RAVI", "5", "149.25")))
                .session(session).with(csrf()));

        assertThat(output).contains("Customer " + asha + " unflagged by admin", "predictions cleared by admin",
                "Scan by admin finished", "Upload by admin finished");
    }

    // what a restart does: the same startup code runs again, with other settings
    private void restartWithPasswords(String admin, String agent, String demo) {
        new AccountSetup(jdbc, passwordEncoder, admin, agent, demo).run();
    }

    private MockHttpSession login(String username, String password) throws Exception {
        return (MockHttpSession) mockMvc.perform(formLogin().user(username).password(password))
                .andReturn().getRequest().getSession();
    }
}
