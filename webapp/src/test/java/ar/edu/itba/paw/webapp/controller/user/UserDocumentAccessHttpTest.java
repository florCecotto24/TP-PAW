package ar.edu.itba.paw.webapp.controller.user;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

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
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * Who reads, replaces or deletes the identity documents of a user ({@code /users/{id}/documents/{documentType}}),
 * through the real filters down to an in-memory database where the owner has a license on file.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class UserDocumentAccessHttpTest {

    private static final String OWNER = "owner@example.com";
    private static final String STRANGER = "stranger@example.com";
    private static final String ADMIN = "admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final byte[] PDF = "%PDF-1.4\n%%EOF".getBytes(StandardCharsets.UTF_8);
    private static final long MISSING_USER_ID = 999_999L;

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
        insertAccount(OWNER, "USER");
        insertAccount(STRANGER, "USER");
        insertAccount(ADMIN, "ADMIN");
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes,"
                        + " created_at) VALUES (?, 'license.pdf', 'application/pdf', ?, ?, ?)",
                idOf(OWNER), PDF, PDF.length, LocalDateTime.of(2026, 3, 1, 10, 0));
        jdbcTemplate.update("UPDATE users SET license_file_id = (SELECT MAX(id) FROM stored_files) WHERE email = ?",
                OWNER);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        jdbcTemplate.update("UPDATE users SET license_file_id = NULL, identity_file_id = NULL");
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "stored_files", "users");
    }

    @ParameterizedTest
    @ValueSource(strings = {OWNER, ADMIN})
    void testTheOwnerAndAnAdminDownloadTheDocument(final String viewer) throws Exception {
        // 1.Arrange — the license of setUp

        // 2.Act
        final MockHttpServletResponse response = api.get(license(OWNER), null, basic(viewer));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("application/pdf", response.getContentType());
        assertArrayEquals(PDF, response.getContentAsByteArray());
    }

    @Test
    void testTheDocumentIsNeverKeptByACacheNorShownInline() throws Exception {
        // 1.Arrange — the license of setUp

        // 2.Act
        final MockHttpServletResponse response = api.get(license(OWNER), null, basic(OWNER));

        // 3.Assert
        final String cacheControl = response.getHeader("Cache-Control");
        assertTrue(cacheControl.contains("no-store") && cacheControl.contains("private"), cacheControl);
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
        assertTrue(response.getHeader("Content-Disposition").startsWith("attachment"),
                response.getHeader("Content-Disposition"));
        assertNull(response.getHeader("ETag"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"license", "identity"})
    void testAnUploadedDocumentIsDownloadedWithTheExtensionOfItsType(final String documentType) throws Exception {
        // 1.Arrange
        final String document = "/users/" + idOf(OWNER) + "/documents/" + documentType;
        api.put(document, "application/pdf", PDF, null, basic(OWNER));

        // 2.Act
        final MockHttpServletResponse response = api.get(document, null, basic(OWNER));

        // 3.Assert
        assertEquals("attachment; filename=\"" + documentType + ".pdf\"", response.getHeader("Content-Disposition"));
    }

    @Test
    void testTheDocumentIsUnauthorizedWithoutASession() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get(license(OWNER), null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertTrue(response.getContentAsString().indexOf("%PDF") < 0);
    }

    @Test
    void testTheDocumentIsForbiddenToAnotherUserAndTheBytesDoNotLeak() throws Exception {
        // 1.Arrange — the stranger asks for the owner's license

        // 2.Act
        final MockHttpServletResponse response = api.get(license(OWNER), null, basic(STRANGER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(VndMediaType.ERROR_V1_JSON, response.getContentType().split(";")[0]);
        assertTrue(response.getContentAsString().indexOf("%PDF") < 0);
    }

    @Test
    void testADocumentTheUserNeverUploadedIsNotFound() throws Exception {
        // 1.Arrange — the owner has a license but no identity document

        // 2.Act
        final MockHttpServletResponse response =
                api.get("/users/" + idOf(OWNER) + "/documents/identity", null, basic(OWNER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"passport", "LICENSE"})
    void testAnUnknownDocumentTypeIsNotFound(final String documentType) throws Exception {
        // 1.Arrange — "passport" is not a document type, and the URN of the license is in lower case

        // 2.Act
        final MockHttpServletResponse response =
                api.get("/users/" + idOf(OWNER) + "/documents/" + documentType, null, basic(OWNER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testAnAdminAsksForTheDocumentOfAUserThatDoesNotExist() throws Exception {
        // 1.Arrange — no user has MISSING_USER_ID

        // 2.Act
        final MockHttpServletResponse response =
                api.get("/users/" + MISSING_USER_ID + "/documents/license", null, basic(ADMIN));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testTheOwnerReplacesTheDocumentAndTheNewBytesAreStored() throws Exception {
        // 1.Arrange — a new license
        final byte[] replacement = "%PDF-1.7\n%%EOF".getBytes(StandardCharsets.UTF_8);

        // 2.Act
        final MockHttpServletResponse response =
                api.put(license(OWNER), "application/pdf", replacement, null, basic(OWNER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertArrayEquals(replacement, storedLicense());
    }

    @Test
    void testUploadingAnUnknownDocumentTypeIsNotFoundAndStoresNothing() throws Exception {
        // 1.Arrange — "passport" is not a document type

        // 2.Act
        final MockHttpServletResponse response = api.put(
                "/users/" + idOf(OWNER) + "/documents/passport", "application/pdf", PDF, null, basic(OWNER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "stored_files"));
    }

    @Test
    void testUploadingIsUnauthorizedWithoutASession() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.put(license(OWNER), "application/pdf", PDF, null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {STRANGER, ADMIN})
    void testUploadingForAnotherUserIsForbiddenAndStoresNothing(final String viewer) throws Exception {
        // 1.Arrange — someone else replaces the owner's license

        // 2.Act
        final MockHttpServletResponse response =
                api.put(license(OWNER), "application/pdf", "other".getBytes(StandardCharsets.UTF_8), null, basic(viewer));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "stored_files"));
        assertArrayEquals(PDF, storedLicense());
    }

    @Test
    void testTheOwnerDeletesTheDocument() throws Exception {
        // 1.Arrange — the license of setUp

        // 2.Act
        final MockHttpServletResponse response = api.delete(license(OWNER), null, basic(OWNER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertNull(jdbcTemplate.queryForObject(
                "SELECT license_file_id FROM users WHERE email = ?", Long.class, OWNER));
    }

    @Test
    void testDeletingIsUnauthorizedWithoutASession() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.delete(license(OWNER), null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {STRANGER, ADMIN})
    void testDeletingTheDocumentOfAnotherUserIsForbiddenAndKeepsIt(final String viewer) throws Exception {
        // 1.Arrange — someone else deletes the owner's license

        // 2.Act
        final MockHttpServletResponse response = api.delete(license(OWNER), null, basic(viewer));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT license_file_id FROM users WHERE email = ?", Long.class, OWNER));
    }

    private String license(final String email) {
        return "/users/" + idOf(email) + "/documents/license";
    }

    private byte[] storedLicense() {
        return jdbcTemplate.queryForObject(
                "SELECT f.byte_array FROM stored_files f JOIN users u ON u.license_file_id = f.id WHERE u.email = ?",
                byte[].class, OWNER);
    }

    private long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private static String basic(final String email) {
        return ApiHttpClient.basic(email, PASSWORD);
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated,"
                        + " member_since, user_role) VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }
}
