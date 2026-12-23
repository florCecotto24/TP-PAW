package ar.edu.itba.paw.webapp.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.jdbc.JdbcTestUtils;
import org.springframework.web.context.WebApplicationContext;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.dto.rest.ValidationErrorDto;

/** A malformed JSON body answers the project's error type, through the real filters and Jersey providers. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class MalformedJsonHttpTest {

    private static final String OWNER_EMAIL = "owner@example.com";
    private static final String PASSWORD = "secret-pass-12";

    @Autowired
    private DataSource dataSource;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private WebApplicationContext applicationContext;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;

    @Autowired
    @Qualifier("rydenLocaleFilter")
    private Filter rydenLocaleFilter;

    private ApiHttpClient api;

    @BeforeEach
    void setUp() throws Exception {
        final JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Owner', ?, TRUE, DATE '2024-01-01', 'USER')",
                OWNER_EMAIL, passwordEncoder.encode(PASSWORD));
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(new JdbcTemplate(dataSource), "users");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"forename\": \"Ada\", ",
            "not json at all",
            "{\"forename\": {\"nested\": 1}, \"surname\": \"L\", \"email\": \"a@b.com\"}",
            "{\"forename\": [\"Ada\"], \"surname\": \"L\", \"email\": \"a@b.com\"}"
    })
    void testAMalformedBodyIsABadRequestWithTheErrorType(final String body) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = register(body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(response.getContentType().startsWith(ErrorDto.mediaType()), response.getContentType());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"forename\": %s}", "{\"forename\": {\"nested\": %s}}"})
    void testANumberLongerThanTheParserAcceptsIsABadRequestWithTheErrorType(final String template) throws Exception {
        // 1.Arrange
        final String body = String.format(template, "1".repeat(1001));

        // 2.Act
        final MockHttpServletResponse response = register(body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(response.getContentType().startsWith(ErrorDto.mediaType()), response.getContentType());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"forename\": \"Ada\", ", "{\"forename\": {\"nested\": 1}}"})
    void testTheBodyNamesNothingOfTheFramework(final String body) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final String answer = register(body).getContentAsString(StandardCharsets.UTF_8);

        // 3.Assert
        assertFalse(answer.contains("com.fasterxml"), answer);
        assertFalse(answer.contains("org.glassfish"), answer);
        assertFalse(answer.contains("line:"), answer);
        assertFalse(answer.contains("Unexpected"), answer);
    }

    @Test
    void testAFieldTheBodyDoesNotTakeIsNamedInTheAnswer() throws Exception {
        // 1.Arrange — what a GET of the user carries, sent back
        final String body = "{\"links\": {}}";

        // 2.Act
        final MockHttpServletResponse response = register(body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(response.getContentType().startsWith(ValidationErrorDto.mediaType()), response.getContentType());
        assertTrue(response.getContentAsString(StandardCharsets.UTF_8).contains("\"field\":\"links\""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"brand\": ", "null"})
    void testABrokenCarPartOfTheMultipartPublishIsAnErrorTypeToo(final String carPart) throws Exception {
        // 1.Arrange — the part is read by the controller, not by Jersey's body reader
        final String boundary = "ryden-boundary";
        final String body = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"car\"\r\n"
                + "Content-Type: " + VndMediaType.CAR_CREATE_V1_JSON + "\r\n\r\n"
                + carPart + "\r\n"
                + "--" + boundary + "--\r\n";

        // 2.Act
        final MockHttpServletResponse response = api.post(
                "/cars", "multipart/form-data; boundary=" + boundary, body,
                VndMediaType.CAR_PRIVATE_V1_JSON,
                ApiHttpClient.basic(OWNER_EMAIL, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(response.getContentType().startsWith(ErrorDto.mediaType()), response.getContentType());
        assertTrue(response.getContentAsString(StandardCharsets.UTF_8).contains("\"error.malformedJson\""));
    }

    private MockHttpServletResponse register(final String body) throws Exception {
        return api.post("/users", VndMediaType.USER_CREATE_V1_JSON, body, VndMediaType.USER_V1_JSON, null);
    }
}
