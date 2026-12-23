package ar.edu.itba.paw.webapp.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Locale;

import javax.servlet.Filter;
import javax.servlet.http.Cookie;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.MessageSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.jdbc.JdbcTestUtils;
import org.springframework.web.context.WebApplicationContext;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * The language of an API error through the real chain: locale filter, Spring Security, locale filter, Jersey.
 * The error is a 404 of Jersey ({@code user.account.notFound}), a 401 of the security chain itself
 * ({@code auth.credentials.invalid}) or a field error of Bean Validation.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class LocaleHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Locale SPANISH = new Locale("es");
    private static final String PASSWORD = "secret-pass-12";
    private static final String ENGLISH_USER = "english@example.com";
    private static final String SPANISH_USER = "spanish@example.com";
    private static final String MISSING_USER_PATH = "/users/999999";
    private static final String NOT_FOUND = "user.account.notFound";
    private static final String BAD_CREDENTIALS = "auth.credentials.invalid";
    private static final String FORENAME_REQUIRED = "register.forename.required";
    private static final String REGISTRATION_WITHOUT_FORENAME =
            "{\"surname\": \"Lovelace\", \"email\": \"ada@example.com\", \"password\": \"" + PASSWORD
                    + "\", \"passwordConfirm\": \"" + PASSWORD + "\"}";

    @Autowired
    private DataSource dataSource;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private MessageSource messageSource;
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
        insertAccount(ENGLISH_USER, "en");
        insertAccount(SPANISH_USER, "es");
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(
                jdbcTemplate, "otp_attempt_windows", "email_verification_codes", "users");
    }

    @Test
    void testSignedInUserWithEnglishPreferenceGetsEnglish() throws Exception {
        // 1.Arrange — the English user of setUp

        // 2.Act
        final MockHttpServletResponse response = missingUser(ApiHttpClient.basic(ENGLISH_USER, PASSWORD), null);

        // 3.Assert
        assertEquals(message(NOT_FOUND, Locale.ENGLISH), messageOf(response));
    }

    @Test
    void testSignedInUserWithSpanishPreferenceGetsSpanish() throws Exception {
        // 1.Arrange — the Spanish user of setUp

        // 2.Act
        final MockHttpServletResponse response = missingUser(ApiHttpClient.basic(SPANISH_USER, PASSWORD), null);

        // 3.Assert
        assertEquals(message(NOT_FOUND, SPANISH), messageOf(response));
    }

    @Test
    void testAnonymousWithoutHeaderGetsSpanish() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = missingUser(null, null);

        // 3.Assert
        assertEquals(message(NOT_FOUND, SPANISH), messageOf(response));
    }

    @Test
    void testTheOldLanguageCookieIsIgnored() throws Exception {
        // 1.Arrange — no session; the SPA never set this cookie, the language goes in Accept-Language

        // 2.Act
        final MockHttpServletResponse response = api.get(MISSING_USER_PATH, VndMediaType.USER_V1_JSON, null,
                request -> request.setCookies(new Cookie("RYDEN_LOCALE", "en")));

        // 3.Assert
        assertEquals(message(NOT_FOUND, SPANISH), messageOf(response));
    }

    @ParameterizedTest
    @CsvSource(value = {"en", "en-US;q=0.9", "'fr;q=0.9, en;q=0.5'"})
    void testAcceptLanguageWithEnglishGetsEnglish(final String header) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = missingUser(null, header);

        // 3.Assert
        assertEquals(message(NOT_FOUND, Locale.ENGLISH), messageOf(response));
    }

    @Test
    void testAcceptLanguageWinsOverTheSignedInUserPreference() throws Exception {
        // 1.Arrange — the Spanish user of setUp

        // 2.Act
        final MockHttpServletResponse response = missingUser(ApiHttpClient.basic(SPANISH_USER, PASSWORD), "en");

        // 3.Assert
        assertEquals(message(NOT_FOUND, Locale.ENGLISH), messageOf(response));
    }

    @ParameterizedTest
    @CsvSource(value = {"fr", "*", "'not a language;;'"})
    void testUnsupportedAcceptLanguageFallsThroughToSpanish(final String header) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = missingUser(null, header);

        // 3.Assert
        assertEquals(message(NOT_FOUND, SPANISH), messageOf(response));
    }

    @Test
    void testUnsupportedAcceptLanguageFallsThroughToTheSignedInUserPreference() throws Exception {
        // 1.Arrange — the English user of setUp

        // 2.Act
        final MockHttpServletResponse response = missingUser(ApiHttpClient.basic(ENGLISH_USER, PASSWORD), "fr");

        // 3.Assert
        assertEquals(message(NOT_FOUND, Locale.ENGLISH), messageOf(response));
    }

    @Test
    void testAnErrorVariesOnTheLanguage() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = missingUser(null, null);

        // 3.Assert
        assertTrue(varies(response, "Accept-Language"), () -> "Vary: " + response.getHeaders("Vary"));
    }

    @Test
    void testSecurityChainErrorFollowsAcceptLanguage() throws Exception {
        // 1.Arrange — a wrong password

        // 2.Act
        final MockHttpServletResponse response = configWithWrongPassword("en");

        // 3.Assert
        assertEquals(message(BAD_CREDENTIALS, Locale.ENGLISH), messageOf(response));
    }

    @Test
    void testSecurityChainErrorIsSpanishWithoutHeader() throws Exception {
        // 1.Arrange — a wrong password

        // 2.Act
        final MockHttpServletResponse response = configWithWrongPassword(null);

        // 3.Assert
        assertEquals(message(BAD_CREDENTIALS, SPANISH), messageOf(response));
    }

    @Test
    void testSecurityChainErrorVariesOnTheLanguage() throws Exception {
        // 1.Arrange — a wrong password

        // 2.Act
        final MockHttpServletResponse response = configWithWrongPassword(null);

        // 3.Assert
        assertTrue(varies(response, "Accept-Language"), () -> "Vary: " + response.getHeaders("Vary"));
    }

    @ParameterizedTest
    @CsvSource(value = {"en,en", "NULL,es"}, nullValues = "NULL")
    void testFieldErrorOfBeanValidationIsInTheRequestLanguage(final String header, final String expected)
            throws Exception {
        // 1.Arrange — a registration without forename

        // 2.Act
        final MockHttpServletResponse response = api.post("/users", VndMediaType.USER_CREATE_V1_JSON,
                REGISTRATION_WITHOUT_FORENAME, VndMediaType.USER_V1_JSON, null,
                request -> localize(request, header));

        // 3.Assert
        assertEquals(400, response.getStatus());
        final JsonNode error = MAPPER.readTree(response.getContentAsByteArray()).path("errors").path(0);
        assertEquals("forename", error.path("field").asText());
        assertEquals(message(FORENAME_REQUIRED, new Locale(expected)), error.path("message").asText());
    }

    private MockHttpServletResponse configWithWrongPassword(final String header) throws Exception {
        return api.get("/config", VndMediaType.CLIENT_CONFIG_V1_JSON,
                ApiHttpClient.basic(ENGLISH_USER, "not-the-password"), request -> localize(request, header));
    }

    private MockHttpServletResponse missingUser(final String authorization, final String header) throws Exception {
        return api.get(MISSING_USER_PATH, VndMediaType.USER_V1_JSON, authorization,
                request -> localize(request, header));
    }

    private static void localize(final MockHttpServletRequest request, final String header) {
        if (header != null) {
            request.addHeader("Accept-Language", header);
        }
    }

    private static boolean varies(final MockHttpServletResponse response, final String header) {
        return response.getHeaders("Vary").stream()
                .flatMap(value -> Arrays.stream(value.split(",")))
                .anyMatch(token -> token.trim().equalsIgnoreCase(header));
    }

    private String message(final String code, final Locale locale) {
        return messageSource.getMessage(code, null, locale);
    }

    private static String messageOf(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsByteArray()).path("message").asText();
    }

    private void insertAccount(final String email, final String latestLocale) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role,"
                        + " latest_locale) VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', 'USER', ?)",
                email, passwordEncoder.encode(PASSWORD), latestLocale);
    }
}
