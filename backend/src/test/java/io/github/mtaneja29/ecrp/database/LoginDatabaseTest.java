package io.github.mtaneja29.ecrp.database;

import static io.github.mtaneja29.ecrp.TestCsv.HEADER;
import static io.github.mtaneja29.ecrp.TestCsv.file;
import static io.github.mtaneja29.ecrp.TestCsv.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.FormLoginRequestBuilder;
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
        mockMvc.perform(apiLogin(username, password))
                .andExpect(status().isNoContent())
                .andExpect(authenticated().withUsername(username).withRoles(role));
    }

    @ParameterizedTest
    @CsvSource({"admin, demo-test", "nobody, admin-test"})
    void wrongPasswordAndUnknownUserGetTheSameAnswer(String username, String password) throws Exception {
        mockMvc.perform(apiLogin(username, password))
                .andExpect(unauthenticated())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Wrong username or password."));
    }

    @Test
    void demoLoginThatEveryoneCanReadIsTheDemoAccountOnly() throws Exception {
        mockMvc.perform(get("/api/demo"))
                .andExpect(status().isOk())
                .andExpect(content().string("{\"username\":\"demo\",\"password\":\"demo-test\"}"));

        mockMvc.perform(get("/api/me").session(login("demo", "demo-test")))
                .andExpect(jsonPath("$.username").value("demo"))
                .andExpect(jsonPath("$.role").value("DEMO"));
    }

    @ParameterizedTest
    @CsvSource({"same, agent-test, same", "admin-test, same, same"})
    void appRefusesToStartIfTheDemoPasswordIsAlsoASecretOne(String admin, String agent, String demo) {
        assertThatThrownBy(() -> restartWithPasswords(admin, agent, demo))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void blankPasswordsMayBeTheSame() {
        restartWithPasswords("", "", "");

        assertThat(count("users")).isZero();
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        MockHttpSession session = login("agent", "agent-test");
        mockMvc.perform(get("/api/me").session(session)).andExpect(jsonPath("$.username").value("agent"));

        mockMvc.perform(post("/api/logout").session(session).with(csrf())).andExpect(status().isNoContent());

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

        mockMvc.perform(apiLogin("admin", "admin-test")).andExpect(unauthenticated());
        mockMvc.perform(apiLogin("admin", "changed")).andExpect(authenticated());
    }

    @Test
    void blankPasswordMeansNoAccountEvenIfThereWasOneBefore() throws Exception {
        restartWithPasswords("admin-test", "agent-test", "");

        mockMvc.perform(apiLogin("demo", "demo-test")).andExpect(unauthenticated());
        assertThat(count("users")).isEqualTo(2);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void logSaysWhoDidIt(CapturedOutput output) throws Exception {
        MockHttpSession session = login("admin", "admin-test");
        long asha = addCustomer("ASHA");
        addPrediction(asha, 0.1, "PENDING");

        mockMvc.perform(post("/api/customers/{id}/unflag", asha).session(session).with(csrf()));
        mockMvc.perform(post("/api/customers/{id}/undo-unflag", asha).session(session).with(csrf()));
        mockMvc.perform(delete("/api/customers").session(session).with(csrf()));
        mockMvc.perform(post("/api/scan").session(session).with(csrf())); // no customers, so no ML service needed
        mockMvc.perform(multipart("/api/upload").file(file(HEADER + row("RAVI", "5", "149.25")))
                .session(session).with(csrf()));

        assertThat(output).contains("Customer " + asha + " set to UNFLAGGED by admin",
                "Customer " + asha + " set to PENDING by admin", "predictions cleared by admin",
                "Scan by admin finished", "Upload by admin finished");
    }

    // what a restart does: the same startup code runs again, with other settings
    private void restartWithPasswords(String admin, String agent, String demo) {
        new AccountSetup(jdbc, passwordEncoder, admin, agent, demo).run();
    }

    private MockHttpSession login(String username, String password) throws Exception {
        return (MockHttpSession) mockMvc.perform(apiLogin(username, password))
                .andReturn().getRequest().getSession();
    }

    private FormLoginRequestBuilder apiLogin(String username, String password) {
        return formLogin("/api/login").user(username).password(password);
    }
}
