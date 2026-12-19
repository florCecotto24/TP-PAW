package ar.edu.itba.paw.webapp.controller.user;

import static org.junit.jupiter.api.Assertions.assertEquals;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.jdbc.JdbcTestUtils;
import org.springframework.web.context.WebApplicationContext;

import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** {@code PUT /users/{id}/documents/{documentType}} takes the file itself as the body, not a multipart form. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class UserDocumentHttpTest {

    private static final String USER = "user@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PDF = "%PDF-1.4\n%%EOF";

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
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', 'USER')",
                USER, passwordEncoder.encode(PASSWORD));
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        jdbcTemplate.update("UPDATE users SET license_file_id = NULL");
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "stored_files", "users");
    }

    @Test
    void testAMultipartFormIsAnUnsupportedMediaType() throws Exception {
        // 1.Arrange
        final String form = "--b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"license.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n" + PDF + "\r\n--b--\r\n";

        // 2.Act
        final MockHttpServletResponse response = upload("multipart/form-data; boundary=b", form);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, response.getStatus());
    }

    @Test
    void testTheFileItselfIsStored() throws Exception {
        // 1.Arrange — a user without documents

        // 2.Act
        final MockHttpServletResponse response = upload("application/pdf", PDF);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "stored_files"));
    }

    private MockHttpServletResponse upload(final String contentType, final String body) throws Exception {
        final long userId = jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, USER);
        return api.put("/users/" + userId + "/documents/license", contentType, body, null,
                ApiHttpClient.basic(USER, PASSWORD));
    }
}
