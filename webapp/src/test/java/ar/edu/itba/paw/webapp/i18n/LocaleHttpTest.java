package ar.edu.itba.paw.webapp.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "email_verification_codes", "users");
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "es", "en"}, nullValues = "NULL")
    void testSignedInUserWithEnglishPreferenceGetsEnglishWhateverTheCookie(final String cookie) throws Exception {
        // 1.Arrange — the English user of setUp

        // 2.Act
        final MockHttpServletResponse response = missingUser(ApiHttpClient.basic(ENGLISH_USER, PASSWORD), cookie, null);

        // 3.Assert
        assertEquals(message(NOT_FOUND, Locale.ENGLISH), messageOf(response));
    }

    @Test
    void testSignedInUserWithSpanishPreferenceGetsSpanishOverTheEnglishCookie() throws Exception {
        // 1.Arrange — the Spanish user of setUp

        // 2.Act
        final MockHttpServletResponse response = missingUser(ApiHttpClient.basic(SPANISH_USER, PASSWORD), "en", null);

        // 3.Assert
        assertEquals(message(NOT_FOUND, SPANISH), messageOf(response));
    }

    @Test
    void testAnonymousWithEnglishCookieGetsEnglish() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = missingUser(null, "en", null);

        // 3.Assert
        assertEquals(message(NOT_FOUND, Locale.ENGLISH), messageOf(response));
    }

    @Test
    void testAnonymousWithoutCookieNorHeaderGetsSpanish() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = missingUser(null, null, null);

        // 3.Assert
        assertEquals(message(NOT_FOUND, SPANISH), messageOf(response));
    }

    @ParameterizedTest
    @CsvSource(value = {"en,es", "en-US;q=0.9,NULL", "'fr;q=0.9, en;q=0.5',NULL"}, nullValues = "NULL")
    void testAcceptLanguageWithEnglishWinsOverTheCookie(final String header, final String cookie) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = missingUser(null, cookie, header);

        // 3.Assert
        assertEquals(message(NOT_FOUND, Locale.ENGLISH), messageOf(response));
    }

    @Test
    void testAcceptLanguageWinsOverTheSignedInUserPreference() throws Exception {
        // 1.Arrange — the Spanish user of setUp

        // 2.Act
        final MockHttpServletResponse response =
                missingUser(ApiHttpClient.basic(SPANISH_USER, PASSWORD), null, "en");

        // 3.Assert
        assertEquals(message(NOT_FOUND, Locale.ENGLISH), messageOf(response));
    }

    @ParameterizedTest
    @CsvSource(value = {"fr,en,en", "fr,NULL,es", "*,en,en", "not a language;;,NULL,es"}, nullValues = "NULL")
    void testUnsupportedAcceptLanguageFallsThroughToTheCookieThenSpanish(
            final String header, final String cookie, final String expected) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = missingUser(null, cookie, header);

        // 3.Assert
        assertEquals(message(NOT_FOUND, new Locale(expected)), messageOf(response));
    }

    @Test
    void testUnsupportedAcceptLanguageFallsThroughToTheSignedInUserPreference() throws Exception {
        // 1.Arrange — the English user of setUp

        // 2.Act
        final MockHttpServletResponse response =
                missingUser(ApiHttpClient.basic(ENGLISH_USER, PASSWORD), "es", "fr");

        // 3.Assert
        assertEquals(message(NOT_FOUND, Locale.ENGLISH), messageOf(response));
    }

    @Test
    void testSecurityChainErrorFollowsTheCookie() throws Exception {
        // 1.Arrange — a wrong password

        // 2.Act
        final MockHttpServletResponse response = configWithWrongPassword("en", null);

        // 3.Assert
        assertEquals(401, response.getStatus());
        assertEquals(message(BAD_CREDENTIALS, Locale.ENGLISH), messageOf(response));
    }

    @Test
    void testSecurityChainErrorFollowsAcceptLanguage() throws Exception {
        // 1.Arrange — a wrong password

        // 2.Act
        final MockHttpServletResponse response = configWithWrongPassword("es", "en");

        // 3.Assert
        assertEquals(message(BAD_CREDENTIALS, Locale.ENGLISH), messageOf(response));
    }

    @Test
    void testSecurityChainErrorIsSpanishWithoutCookieNorHeader() throws Exception {
        // 1.Arrange — a wrong password

        // 2.Act
        final MockHttpServletResponse response = configWithWrongPassword(null, null);

        // 3.Assert
        assertEquals(message(BAD_CREDENTIALS, SPANISH), messageOf(response));
    }

    @ParameterizedTest
    @CsvSource(value = {"en,NULL,en", "NULL,en,en", "NULL,NULL,es"}, nullValues = "NULL")
    void testFieldErrorOfBeanValidationIsInTheRequestLanguage(
            final String header, final String cookie, final String expected) throws Exception {
        // 1.Arrange — a registration without forename

        // 2.Act
        final MockHttpServletResponse response = api.post("/users", VndMediaType.USER_V1_JSON,
                REGISTRATION_WITHOUT_FORENAME, VndMediaType.USER_V1_JSON, null,
                request -> localize(request, cookie, header));

        // 3.Assert
        assertEquals(400, response.getStatus());
        final JsonNode error = MAPPER.readTree(response.getContentAsByteArray()).path("errors").path(0);
        assertEquals("forename", error.path("field").asText());
        assertEquals(message(FORENAME_REQUIRED, new Locale(expected)), error.path("message").asText());
    }

    private MockHttpServletResponse configWithWrongPassword(final String cookie, final String header)
            throws Exception {
        return api.get("/config", VndMediaType.CLIENT_CONFIG_V1_JSON,
                ApiHttpClient.basic(ENGLISH_USER, "not-the-password"), request -> localize(request, cookie, header));
    }

    private MockHttpServletResponse missingUser(final String authorization, final String cookie, final String header)
            throws Exception {
        return api.get(MISSING_USER_PATH, VndMediaType.USER_V1_JSON, authorization,
                request -> localize(request, cookie, header));
    }

    private static void localize(final MockHttpServletRequest request, final String cookie, final String header) {
        if (cookie != null) {
            request.setCookies(new Cookie(RydenLocaleResolver.COOKIE_NAME, cookie));
        }
        if (header != null) {
            request.addHeader("Accept-Language", header);
        }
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
