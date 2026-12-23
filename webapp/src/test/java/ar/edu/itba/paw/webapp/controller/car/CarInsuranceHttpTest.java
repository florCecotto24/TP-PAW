package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.jdbc.JdbcTestUtils;
import org.springframework.web.context.WebApplicationContext;

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** The insurance document of a car, through the real filters down to an in-memory database. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarInsuranceHttpTest {

    private static final String OWNER = "insurance-owner@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PLATE = "INS001";
    private static final String PDF = "application/pdf";
    private static final long INSURANCE_ID = 9401;
    private static final String POLICY = "%PDF-1.4 policy";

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

    private JdbcTemplate jdbcTemplate;
    private ApiHttpClient api;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Owner', ?, TRUE, DATE '2024-01-01', 'USER')",
                OWNER, passwordEncoder.encode(PASSWORD));
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain)"
                        + " SELECT id, ?, 'MANUAL', 'GASOLINE' FROM users WHERE email = ?", PLATE, OWNER);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "cars", "stored_files", "users");
    }

    @Test
    void testTheOwnerDownloadsTheDocumentTheCarHas() throws Exception {
        // 1.Arrange
        insertInsurance();

        // 2.Act
        final MockHttpServletResponse response = send("GET", null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertArrayEquals(POLICY.getBytes(StandardCharsets.UTF_8), response.getContentAsByteArray());
    }

    @Test
    void testACarWithoutADocumentHasNothingToDownload() throws Exception {
        // 1.Arrange — the car was just inserted, without insurance

        // 2.Act
        final MockHttpServletResponse response = send("GET", null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testTheFirstDocumentAnswersCreatedAtItsOwnUri() throws Exception {
        // 1.Arrange — the car was just inserted, without insurance

        // 2.Act
        final MockHttpServletResponse response = send("PUT", PDF, POLICY);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertTrue(response.getHeader("Location").endsWith("/cars/" + carId() + "/insurance"));
    }

    @Test
    void testTheDocumentIsDownloadedWithTheNameTheServerGivesIt() throws Exception {
        // 1.Arrange — the client sends a name of its own
        api.put("/cars/" + carId() + "/insurance", PDF, POLICY.getBytes(StandardCharsets.UTF_8), null,
                ApiHttpClient.basic(OWNER, PASSWORD), request -> request.addHeader("X-Ryden-Filename", "mine.pdf"));

        // 2.Act
        final MockHttpServletResponse response = send("GET", null, null);

        // 3.Assert
        assertTrue(response.getHeader("Content-Disposition").contains("insurance.pdf"),
                response.getHeader("Content-Disposition"));
    }

    @Test
    void testReplacingTheDocumentAnswersNoContent() throws Exception {
        // 1.Arrange
        insertInsurance();

        // 2.Act
        final MockHttpServletResponse response = send("PUT", PDF, POLICY);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testATypeTheCarDoesNotTakeIsUnsupported() throws Exception {
        // 1.Arrange — neither an image nor a PDF

        // 2.Act
        final MockHttpServletResponse response = send("PUT", "text/html", "<script></script>");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, response.getStatus());
    }

    @Test
    void testAFileThatIsNotADocumentIsRejectedWithItsCode() throws Exception {
        // 1.Arrange — bytes of another type than the declared one

        // 2.Act
        final MockHttpServletResponse response = send("PUT", PDF, "not a pdf");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("car.insurance.invalid", code(response));
    }

    @Test
    void testABlockedOwnerIsForbiddenToReplaceTheDocument() throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE users SET blocked = TRUE, block_reason = 'REFUND_OVERDUE' WHERE email = ?", OWNER);

        // 2.Act
        final MockHttpServletResponse response = send("PUT", PDF, POLICY);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals("car.mutation.ownerBlocked", code(response));
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "stored_files"));
    }

    @ParameterizedTest
    @CsvSource({"PUT, application/pdf, %PDF-1.4 other", "DELETE, , "})
    void testTheDocumentOfADeactivatedCarDoesNotChange(
            final String verb, final String contentType, final String body) throws Exception {
        // 1.Arrange
        insertInsurance();
        jdbcTemplate.update("UPDATE cars SET status = 'deactivated' WHERE plate = ?", PLATE);

        // 2.Act
        final MockHttpServletResponse response = send(verb, contentType, body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals("car.invalidStatusTransition", code(response));
        assertEquals(INSURANCE_ID, jdbcTemplate.queryForObject("SELECT insurance_file_id FROM cars", Long.class));
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "stored_files"));
    }

    private MockHttpServletResponse send(final String verb, final String contentType, final String body)
            throws Exception {
        return api.send(verb, "/cars/" + carId() + "/insurance", contentType, body, null,
                ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private static String code(final MockHttpServletResponse response) throws Exception {
        return new ObjectMapper().readTree(response.getContentAsString()).path("code").asText();
    }

    private void insertInsurance() {
        final byte[] bytes = POLICY.getBytes(StandardCharsets.UTF_8);
        jdbcTemplate.update(
                "INSERT INTO stored_files (id, uploader_user_id, file_name, content_type, byte_array, size_bytes,"
                        + " created_at) SELECT ?, id, 'policy.pdf', ?, ?, ?, CURRENT_TIMESTAMP FROM users"
                        + " WHERE email = ?",
                INSURANCE_ID, PDF, bytes, bytes.length, OWNER);
        jdbcTemplate.update("UPDATE cars SET insurance_file_id = ? WHERE plate = ?", INSURANCE_ID, PLATE);
    }

    private long carId() {
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, PLATE);
    }
}
