package ar.edu.itba.paw.webapp.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.jdbc.JdbcTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;
import ar.edu.itba.paw.models.util.security.OtpCodeDigest;
import ar.edu.itba.paw.services.user.OtpAttemptLimiter;
import ar.edu.itba.paw.services.user.OtpPurgeService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * The paths of the OTP attempt limit through the real filters of {@code web.xml}, over a data source that
 * refuses a second connection while the first one is taken.
 */
@SpringJUnitWebConfig({WebContextSmokeConfig.class, OtpAttemptHttpTest.OneConnectionConfig.class})
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class OtpAttemptHttpTest {

    private static final String EMAIL = "user@example.com";
    private static final String ISSUANCE_KEY = "issue:" + EMAIL;
    private static final String RESET_REQUEST_KEY = "reset:" + EMAIL;
    private static final String LOGIN_KEY = "login:" + EMAIL;
    private static final String PASSWORD = "secret-pass-12";
    private static final String WRONG_PASSWORD = "wrong-pass-12";
    private static final String NEW_PASSWORD = "brand-new-pass-34";
    private static final String NEW_PASSWORD_PATCH =
            "{\"password\": \"" + NEW_PASSWORD + "\", \"passwordConfirm\": \"" + NEW_PASSWORD + "\"}";
    private static final String VERIFY_PATCH = "{\"emailVerified\": true}";
    private static final String CODE = "123456";
    private static final String WRONG_CODE = "000000";
    private static final String SALT = "0123456789abcdef0123456789abcdef";

    static class OneConnectionConfig {

        @Bean
        static BeanPostProcessor oneConnectionAtATime() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(final Object bean, final String beanName) {
                    return bean instanceof DataSource dataSource ? new OneConnectionDataSource(dataSource) : bean;
                }
            };
        }
    }

    @Autowired
    private DataSource dataSource;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private OtpCodeDigest otpCodeDigest;
    @Autowired
    private OtpAttemptLimiter otpAttemptLimiter;
    @Autowired
    private OtpPurgeService otpPurgeService;
    @Autowired
    private EntityManagerFactory entityManagerFactory;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private WebApplicationContext applicationContext;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;

    @Autowired
    @Qualifier("rydenLocaleFilter")
    private Filter rydenLocaleFilter;

    private JdbcTemplate jdbcTemplate;
    private ApiHttpClient api;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(
                jdbcTemplate, "email_verification_codes", "password_reset_codes", "otp_attempt_windows", "users");
    }

    @Test
    void testAWrongVerificationCodeIsCountedThoughTheCheckRollsBack() throws Exception {
        // 1.Arrange
        insertAccount(false);
        insertCode("email_verification_codes");

        // 2.Act
        final MockHttpServletResponse response = signIn(WRONG_CODE);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals(1, attempts(EMAIL));
    }

    @Test
    void testAWrongVerificationCodeReadsAsAnyWrongCredential() throws Exception {
        // 1.Arrange — the same answer as an unknown email, so it does not tell that the account exists.
        insertAccount(false);
        insertCode("email_verification_codes");

        // 2.Act
        final MockHttpServletResponse response = signIn(WRONG_CODE);

        // 3.Assert
        assertEquals("invalid_credentials", errorCode(response));
    }

    @Test
    void testAnUnknownEmailReadsAsAnyWrongCredential() throws Exception {
        // 1.Arrange — no account at all

        // 2.Act
        final MockHttpServletResponse response = signIn(WRONG_CODE);

        // 3.Assert
        assertEquals("invalid_credentials", errorCode(response));
    }

    @Test
    void testAWrongResetCodeIsCounted() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertCode("password_reset_codes");

        // 2.Act
        final MockHttpServletResponse response = signIn(WRONG_CODE);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals(1, attempts(EMAIL));
    }

    @Test
    void testTheRightVerificationCodeAloneVerifiesNothing() throws Exception {
        // 1.Arrange — a GET is safe: signing in with the code only names the account
        insertAccount(false);
        insertCode("email_verification_codes");

        // 2.Act
        signIn(CODE);

        // 3.Assert
        assertEquals(0, JdbcTestUtils.countRowsInTableWhere(jdbcTemplate, "users", "email_validated = TRUE"));
    }

    @Test
    void testTheRightVerificationCodeAloneIssuesNoTokens() throws Exception {
        // 1.Arrange
        insertAccount(false);
        insertCode("email_verification_codes");

        // 2.Act
        final MockHttpServletResponse response = signIn(CODE);

        // 3.Assert
        assertNull(response.getHeader("X-Access-Token"));
    }

    @Test
    void testTheEighthAttemptWithTheRightCodeVerifiesTheEmailAndClearsTheWindow() throws Exception {
        // 1.Arrange
        insertAccount(false);
        insertCode("email_verification_codes");
        insertWindow(EMAIL, 7);

        // 2.Act
        final MockHttpServletResponse response = patchUser(VERIFY_PATCH, ApiHttpClient.basic(EMAIL, CODE));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTableWhere(jdbcTemplate, "users", "email_validated = TRUE"));
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "otp_attempt_windows"));
    }

    @Test
    void testVerifyingTheEmailUsesTheCodeUp() throws Exception {
        // 1.Arrange
        insertAccount(false);
        insertCode("email_verification_codes");

        // 2.Act
        patchUser(VERIFY_PATCH, ApiHttpClient.basic(EMAIL, CODE));

        // 3.Assert
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "email_verification_codes"));
    }

    @Test
    void testVerifyingTheEmailAnswersASession() throws Exception {
        // 1.Arrange — the code, used once, gives the access and refresh tokens a password would
        insertAccount(false);
        insertCode("email_verification_codes");

        // 2.Act
        final MockHttpServletResponse response = patchUser(VERIFY_PATCH, ApiHttpClient.basic(EMAIL, CODE));

        // 3.Assert
        assertNotNull(response.getHeader("X-Access-Token"));
        assertNotNull(response.getHeader("X-Refresh-Token"));
    }

    @Test
    void testAVerificationCodeChangesNothingButTheVerification() throws Exception {
        // 1.Arrange
        insertAccount(false);
        insertCode("email_verification_codes");

        // 2.Act
        final MockHttpServletResponse response = patchUser(
                "{\"emailVerified\": true, \"forename\": \"Other\"}", ApiHttpClient.basic(EMAIL, CODE));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTableWhere(jdbcTemplate, "users", "email_validated = TRUE"));
    }

    @Test
    void testAResetCodeCannotVerifyAnEmail() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertCode("password_reset_codes");

        // 2.Act
        final MockHttpServletResponse response = patchUser(VERIFY_PATCH, ApiHttpClient.basic(EMAIL, CODE));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testTheNinthAttemptIsRejectedWithTheRightCode() throws Exception {
        // 1.Arrange
        insertAccount(false);
        insertCode("email_verification_codes");
        insertWindow(EMAIL, 8);

        // 2.Act
        final MockHttpServletResponse response = signIn(CODE);

        // 3.Assert
        assertEquals(429, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "email_verification_codes"));
    }

    @Test
    void testALockedOutSignInSaysWhenToRetry() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertCode("password_reset_codes");
        insertWindow(EMAIL, 8);

        // 2.Act
        final MockHttpServletResponse response = signIn(CODE);

        // 3.Assert
        assertEquals(429, response.getStatus());
        assertEquals("otp_rate_limited", errorCode(response));
        assertRetryAfterWithin(response, Duration.ofMinutes(15));
    }

    @Test
    void testAWrongPasswordWithoutAnActiveCodeCountsOnlyAgainstTheLogin() throws Exception {
        // 1.Arrange
        insertAccount(true);

        // 2.Act
        final MockHttpServletResponse response = signIn(WRONG_PASSWORD);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals("invalid_credentials", errorCode(response));
        assertEquals(1, attempts(LOGIN_KEY));
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "otp_attempt_windows"));
    }

    @Test
    void testPastTheLoginLimitAWrongPasswordIsRejectedAndSaysWhenToRetry() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertWindow(LOGIN_KEY, 8);

        // 2.Act
        final MockHttpServletResponse response = signIn(WRONG_PASSWORD);

        // 3.Assert
        assertEquals(429, response.getStatus());
        assertEquals("login_rate_limited", errorCode(response));
        assertRetryAfterWithin(response, Duration.ofMinutes(15));
    }

    @Test
    void testPastTheLoginLimitTheRightPasswordIsRejectedToo() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertWindow(LOGIN_KEY, 8);

        // 2.Act
        final MockHttpServletResponse response = signIn(PASSWORD);

        // 3.Assert
        assertEquals(429, response.getStatus());
        assertEquals("login_rate_limited", errorCode(response));
    }

    @Test
    void testPastTheLoginLimitTheMessagePointsToThePasswordReset() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertWindow(LOGIN_KEY, 8);

        // 2.Act
        final MockHttpServletResponse response = signIn(PASSWORD);

        // 3.Assert
        assertEquals(
                "Demasiadas contraseñas incorrectas. Esperá unos minutos o restablecé tu contraseña para entrar ahora.",
                new ObjectMapper().readTree(response.getContentAsString(StandardCharsets.UTF_8)).path("message").asText());
    }

    @Test
    void testPastTheLoginLimitTheRightPasswordIssuesNoTokens() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertWindow(LOGIN_KEY, 8);

        // 2.Act
        final MockHttpServletResponse response = signIn(PASSWORD);

        // 3.Assert
        assertNull(response.getHeader("X-Access-Token"));
    }

    @Test
    void testTheRightPasswordClearsOnlyTheLoginWindow() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertWindow(LOGIN_KEY, 7);
        insertWindow(EMAIL, 8);

        // 2.Act
        final MockHttpServletResponse response = signIn(PASSWORD);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(8, attempts(EMAIL));
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "otp_attempt_windows"));
    }

    @Test
    void testPastTheLoginLimitTheResetStillWorksAndTheNewPasswordSignsIn() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertCode("password_reset_codes");
        insertWindow(LOGIN_KEY, 8);

        // 2.Act
        final MockHttpServletResponse reset = patchUser(NEW_PASSWORD_PATCH, ApiHttpClient.basic(EMAIL, CODE));
        final MockHttpServletResponse login = signIn(NEW_PASSWORD);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, reset.getStatus());
        assertEquals(HttpServletResponse.SC_OK, login.getStatus());
    }

    @Test
    void testAnAccountWithoutAPasswordIsSentToTheResetAndNothingIsWritten() throws Exception {
        // 1.Arrange
        insertAccountWithoutPassword();

        // 2.Act
        final MockHttpServletResponse response = signIn(PASSWORD);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals("password_reset_required", errorCode(response));
        assertEquals("Bearer realm=\"ryden\"", response.getHeader("WWW-Authenticate"));
        assertEquals(1, JdbcTestUtils.countRowsInTableWhere(jdbcTemplate, "users", "password_hash IS NULL"));
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "password_reset_codes"));
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "otp_attempt_windows"));
    }

    @Test
    void testAnAccountWithoutAPasswordSetsOneWithTheResetCode() throws Exception {
        // 1.Arrange
        insertAccountWithoutPassword();
        insertCode("password_reset_codes");

        // 2.Act
        final MockHttpServletResponse reset = patchUser(NEW_PASSWORD_PATCH, ApiHttpClient.basic(EMAIL, CODE));
        final MockHttpServletResponse login = signIn(NEW_PASSWORD);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, reset.getStatus());
        assertEquals(HttpServletResponse.SC_OK, login.getStatus());
    }

    @Test
    void testARequestedResetCodeIsCountedAgainstItsOwnQuota() throws Exception {
        // 1.Arrange
        insertAccount(true);

        // 2.Act
        final MockHttpServletResponse response = requestCode(VndMediaType.USER_PASSWORD_RESET_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "password_reset_codes"));
        assertEquals(1, attempts(RESET_REQUEST_KEY));
    }

    @Test
    void testAResetRequestForAnUnverifiedAccountAnswersTheSameAndIssuesNothing() throws Exception {
        // 1.Arrange
        insertAccount(false);

        // 2.Act
        final MockHttpServletResponse response = requestCode(VndMediaType.USER_PASSWORD_RESET_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "password_reset_codes"));
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "otp_attempt_windows"));
    }

    @Test
    void testAResetRequestOverTheQuotaAnswersTheSameAndIssuesNothing() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertWindow(RESET_REQUEST_KEY, 5);

        // 2.Act
        final MockHttpServletResponse response = requestCode(VndMediaType.USER_PASSWORD_RESET_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "password_reset_codes"));
    }

    @Test
    void testAResetRequestWithAnActiveCodeIsANoOpThoughTheQuotaRanOut() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertCode("password_reset_codes");
        insertWindow(RESET_REQUEST_KEY, 5);

        // 2.Act
        final MockHttpServletResponse response = requestCode(VndMediaType.USER_PASSWORD_RESET_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(5, attempts(RESET_REQUEST_KEY));
    }

    @Test
    void testTheRightResetCodeChangesThePasswordAndClearsTheWindow() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertCode("password_reset_codes");
        insertWindow(EMAIL, 7);

        // 2.Act
        final MockHttpServletResponse response = patchUser(
                NEW_PASSWORD_PATCH, ApiHttpClient.basic(EMAIL, CODE));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertTrue(passwordEncoder.matches(NEW_PASSWORD, jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE email = ?", String.class, EMAIL)));
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "otp_attempt_windows"));
    }

    @Test
    void testTheNewPasswordUsesTheResetCodeUp() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertCode("password_reset_codes");

        // 2.Act
        patchUser(NEW_PASSWORD_PATCH, ApiHttpClient.basic(EMAIL, CODE));

        // 3.Assert
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "password_reset_codes"));
    }

    @ParameterizedTest
    @CsvSource({"DELETE, /users/{id}", "PUT, /users/{id}/documents/license", "PATCH, /cars/3"})
    void testTheResetCodeOpensNothingButThePatchOfItsUser(final String verb, final String path) throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertCode("password_reset_codes");
        final String target = path.replace("{id}", String.valueOf(userId()));

        // 2.Act
        final MockHttpServletResponse response =
                api.send(verb, target, null, null, null, ApiHttpClient.basic(EMAIL, CODE));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void testANewPasswordOver72BytesIsABadRequest() throws Exception {
        // 1.Arrange — 40 characters, 80 bytes
        insertAccount(true);
        insertCode("password_reset_codes");
        final String accented = "\u00e1".repeat(40);

        // 2.Act
        final MockHttpServletResponse response = patchUser(
                "{\"password\": \"" + accented + "\", \"passwordConfirm\": \"" + accented + "\"}",
                ApiHttpClient.basic(EMAIL, CODE));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"password\""), response.getContentAsString());
    }

    @Test
    void testABlankNewPasswordIsABadRequestAndDoesNotSpendTheResetCode() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertCode("password_reset_codes");

        // 2.Act
        final MockHttpServletResponse response = patchUser(
                "{\"password\": \"          \", \"passwordConfirm\": \"          \"}", ApiHttpClient.basic(EMAIL, CODE));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "password_reset_codes"));
        assertTrue(passwordEncoder.matches(PASSWORD, jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE email = ?", String.class, EMAIL)));
    }

    @Test
    void testARequestedVerificationCodeIsCountedAgainstTheIssuanceQuota() throws Exception {
        // 1.Arrange
        insertAccount(false);

        // 2.Act
        final MockHttpServletResponse response = requestCode(VndMediaType.USER_VERIFICATION_CODE_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "email_verification_codes"));
        assertEquals(1, attempts(ISSUANCE_KEY));
    }

    @Test
    void testAVerificationCodeRequestOverTheQuotaIssuesNothing() throws Exception {
        // 1.Arrange
        insertAccount(false);
        insertWindow(ISSUANCE_KEY, 8);

        // 2.Act
        final MockHttpServletResponse response = requestCode(VndMediaType.USER_VERIFICATION_CODE_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "email_verification_codes"));
    }

    @Test
    void testDeletingTheAccountClearsItsWindows() throws Exception {
        // 1.Arrange
        insertAccount(true);
        insertWindow(EMAIL, 3);
        insertWindow(ISSUANCE_KEY, 3);
        insertWindow(RESET_REQUEST_KEY, 3);

        // 2.Act
        final MockHttpServletResponse response =
                api.delete("/users/" + userId(), null, ApiHttpClient.basic(EMAIL, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "otp_attempt_windows"));
    }

    @Test
    void testAnAttemptWhoseWindowWasJustClearedIsCountedOnTheSameEntityManager() {
        // 1.Arrange — the request loaded a window that is no longer stored
        insertWindow(EMAIL, 3);
        final EntityManager requestEntityManager = entityManagerFactory.createEntityManager();
        TransactionSynchronizationManager.bindResource(
                entityManagerFactory, new EntityManagerHolder(requestEntityManager));
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                requestEntityManager.find(OtpAttemptWindow.class, EMAIL);
                requestEntityManager.createNativeQuery("DELETE FROM otp_attempt_windows").executeUpdate();
            });

            // 2.Act
            otpAttemptLimiter.registerAttempt(EMAIL);
        } finally {
            TransactionSynchronizationManager.unbindResource(entityManagerFactory);
            requestEntityManager.close();
        }

        // 3.Assert
        assertEquals(1, attempts(EMAIL));
    }

    @Test
    void testThePurgeDeletesWhatExpiredWithNoTransactionOpen() {
        // 1.Arrange
        insertAccount(true);
        insertCode("password_reset_codes");
        insertCode("email_verification_codes");
        insertWindow(EMAIL, 3);
        insertWindow(RESET_REQUEST_KEY, 5);
        final Timestamp anHourAgo = Timestamp.from(Instant.now().minus(Duration.ofMinutes(61)));
        jdbcTemplate.update("UPDATE password_reset_codes SET created_at = ?, expires_at = ?", anHourAgo, anHourAgo);
        jdbcTemplate.update("UPDATE email_verification_codes SET created_at = ?, expires_at = ?", anHourAgo, anHourAgo);
        jdbcTemplate.update("UPDATE otp_attempt_windows SET window_start = ? WHERE email_key = ?", anHourAgo, EMAIL);

        // 2.Act
        otpPurgeService.purgeExpired();

        // 3.Assert
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "password_reset_codes"));
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "email_verification_codes"));
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "otp_attempt_windows"));
        assertEquals(5, attempts(RESET_REQUEST_KEY));
    }

    private MockHttpServletResponse signIn(final String secret) throws Exception {
        return api.get("/config", VndMediaType.CLIENT_CONFIG_V1_JSON, ApiHttpClient.basic(EMAIL, secret));
    }

    private MockHttpServletResponse requestCode(final String type) throws Exception {
        return api.post("/users", type, "{\"email\": \"" + EMAIL + "\"}", null, null);
    }

    private MockHttpServletResponse patchUser(final String body, final String authorization) throws Exception {
        return api.patch("/users/" + userId(), VndMediaType.USER_PRIVATE_V1_JSON, body,
                VndMediaType.USER_PRIVATE_V1_JSON, authorization);
    }

    private static String errorCode(final MockHttpServletResponse response) throws Exception {
        return new ObjectMapper().readTree(response.getContentAsString()).path("code").asText();
    }

    private static void assertRetryAfterWithin(final MockHttpServletResponse response, final Duration window) {
        final long seconds = Long.parseLong(response.getHeader("Retry-After"));
        assertTrue(seconds > window.toSeconds() - 60 && seconds <= window.toSeconds(), () -> "Retry-After: " + seconds);
    }

    private long userId() {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, EMAIL);
    }

    private int attempts(final String key) {
        return jdbcTemplate.queryForObject(
                "SELECT failures FROM otp_attempt_windows WHERE email_key = ?", Integer.class, key);
    }

    private void insertAccount(final boolean verified) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, ?, DATE '2024-01-01', 'USER')",
                EMAIL, passwordEncoder.encode(PASSWORD), verified);
    }

    private void insertAccountWithoutPassword() {
        insertAccount(true);
        jdbcTemplate.update("UPDATE users SET password_hash = NULL WHERE email = ?", EMAIL);
    }

    private void insertCode(final String table) {
        final Instant now = Instant.now();
        jdbcTemplate.update(
                "INSERT INTO " + table + " (user_id, salt, code, expires_at, created_at) VALUES (?, ?, ?, ?, ?)",
                userId(), SALT, otpCodeDigest.digest(SALT, CODE),
                Timestamp.from(now.plus(Duration.ofMinutes(5))), Timestamp.from(now));
    }

    private void insertWindow(final String key, final int failures) {
        jdbcTemplate.update(
                "INSERT INTO otp_attempt_windows (email_key, failures, window_start) VALUES (?, ?, ?)",
                key, failures, Timestamp.from(Instant.now()));
    }
}
