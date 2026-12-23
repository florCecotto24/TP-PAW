package ar.edu.itba.paw.webapp.controller.user;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;
import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.core.MediaType;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
 * {@code /users/{id}/profile-picture}: anyone may read it, only the user changes it, through the real filters
 * down to an in-memory database where the owner has a picture and the rider has none.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class UserProfilePictureHttpTest {

    private static final String WITH_PICTURE = "pictured@example.com";
    private static final String WITHOUT_PICTURE = "plain@example.com";
    private static final String STRANGER = "stranger@example.com";
    private static final String ADMIN = "admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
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
    private byte[] storedPicture;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        insertAccount(WITH_PICTURE, "USER");
        insertAccount(WITHOUT_PICTURE, "USER");
        insertAccount(STRANGER, "USER");
        insertAccount(ADMIN, "ADMIN");
        storedPicture = png(4, 4);
        jdbcTemplate.update(
                "INSERT INTO images (image_name, content_type, byte_array) VALUES ('profile-picture', 'image/png', ?)",
                (Object) storedPicture);
        jdbcTemplate.update("UPDATE users SET profile_picture_id = (SELECT MAX(id) FROM images) WHERE email = ?",
                WITH_PICTURE);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        jdbcTemplate.update("UPDATE users SET profile_picture_id = NULL");
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "image_variants", "images", "users");
    }

    @Test
    void testAnyoneDownloadsTheBytesOfAPictureWithItsImageType() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get(picture(WITH_PICTURE), null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("image/png", response.getContentType());
        assertArrayEquals(storedPicture, response.getContentAsByteArray());
    }

    @Test
    void testAPictureIsServedWithAnEtagAndMustRevalidateAndNoSniffing() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get(picture(WITH_PICTURE), null, null);

        // 3.Assert
        assertNotNull(response.getHeader("ETag"));
        assertTrue(response.getHeader("Cache-Control").contains("no-cache"), response.getHeader("Cache-Control"));
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
    }

    @Test
    void testThePictureOfTheCurrentVersionIsCachedWithoutRevalidating() throws Exception {
        // 1.Arrange — the v that links.profilePicture carries
        final long imageId = jdbcTemplate.queryForObject(
                "SELECT profile_picture_id FROM users WHERE email = ?", Long.class, WITH_PICTURE);

        // 2.Act
        final MockHttpServletResponse response = api.get(
                picture(WITH_PICTURE), null, null, request -> request.setQueryString("v=" + imageId));

        // 3.Assert
        final String cacheControl = response.getHeader("Cache-Control");
        assertTrue(cacheControl.contains("private"), cacheControl);
        assertTrue(cacheControl.contains("max-age=31536000"), cacheControl);
        assertTrue(cacheControl.contains("immutable"), cacheControl);
        assertFalse(cacheControl.contains("no-cache"), cacheControl);
    }

    @Test
    void testThePictureOfAnOldVersionIsRevalidated() throws Exception {
        // 1.Arrange — a v no current photo has

        // 2.Act
        final MockHttpServletResponse response = api.get(
                picture(WITH_PICTURE), null, null, request -> request.setQueryString("v=0"));

        // 3.Assert
        final String cacheControl = response.getHeader("Cache-Control");
        assertTrue(cacheControl.contains("no-cache"), cacheControl);
        assertFalse(cacheControl.contains("immutable"), cacheControl);
    }

    @Test
    void testAPictureThatHasNotChangedIsNotModified() throws Exception {
        // 1.Arrange — the ETag of a first download
        final String etag = api.get(picture(WITH_PICTURE), null, null).getHeader("ETag");

        // 2.Act
        final MockHttpServletResponse response =
                api.get(picture(WITH_PICTURE), null, null, request -> request.addHeader("If-None-Match", etag));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_MODIFIED, response.getStatus());
    }

    @Test
    void testAReducedCopyIsAskedBySize() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get(
                picture(WITH_PICTURE), null, null, request -> request.setQueryString("size=thumb"));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertTrue(response.getContentType().startsWith("image/"), response.getContentType());
    }

    @Test
    void testAnUnknownSizeIsABadRequest() throws Exception {
        // 1.Arrange — "huge" is not a size

        // 2.Act
        final MockHttpServletResponse response = api.get(
                picture(WITH_PICTURE), null, null, request -> request.setQueryString("size=huge"));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testAUserWithoutAPictureIsNotFound() throws Exception {
        // 1.Arrange — WITHOUT_PICTURE never uploaded one

        // 2.Act
        final MockHttpServletResponse response = api.get(picture(WITHOUT_PICTURE), null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals(VndMediaType.ERROR_V1_JSON, response.getContentType().split(";")[0]);
    }

    @Test
    void testAUserThatDoesNotExistIsNotFound() throws Exception {
        // 1.Arrange — no user has MISSING_USER_ID

        // 2.Act
        final MockHttpServletResponse response = api.get("/users/" + MISSING_USER_ID + "/profile-picture", null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testAClientThatAcceptsNoImageTypeIsNotAcceptable() throws Exception {
        // 1.Arrange — the client only takes JSON

        // 2.Act
        final MockHttpServletResponse response = api.get(picture(WITH_PICTURE), MediaType.APPLICATION_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_ACCEPTABLE, response.getStatus());
    }

    @Test
    void testAFirstPictureIsCreatedAtItsOwnUri() throws Exception {
        // 1.Arrange — WITHOUT_PICTURE has none

        // 2.Act
        final MockHttpServletResponse response =
                put(WITHOUT_PICTURE, basic(WITHOUT_PICTURE), "image/png", png(8, 8));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertTrue(response.getHeader("Location").endsWith(picture(WITHOUT_PICTURE)), response.getHeader("Location"));
    }

    @Test
    void testReplacingAPictureAnswersNoContent() throws Exception {
        // 1.Arrange — WITH_PICTURE already has one

        // 2.Act
        final MockHttpServletResponse response = put(WITH_PICTURE, basic(WITH_PICTURE), "image/png", png(8, 8));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testTheUserUploadsAPictureAndItIsStoredForThem() throws Exception {
        // 1.Arrange — WITHOUT_PICTURE has none
        final byte[] upload = png(8, 8);

        // 2.Act
        put(WITHOUT_PICTURE, basic(WITHOUT_PICTURE), "image/png", upload);

        // 3.Assert
        assertEquals(1, JdbcTestUtils.countRowsInTableWhere(
                jdbcTemplate, "users", "email = '" + WITHOUT_PICTURE + "' AND profile_picture_id IS NOT NULL"));
    }

    @Test
    void testTheUploadedPictureIsTheOneDownloadedAfterwards() throws Exception {
        // 1.Arrange — WITHOUT_PICTURE uploads a picture
        final byte[] upload = png(8, 8);
        put(WITHOUT_PICTURE, basic(WITHOUT_PICTURE), "image/png", upload);

        // 2.Act
        final MockHttpServletResponse response = api.get(picture(WITHOUT_PICTURE), null, null);

        // 3.Assert
        assertArrayEquals(upload, response.getContentAsByteArray());
    }

    @Test
    void testAFileThatIsNotAnImageIsAnUnsupportedMediaTypeAndNothingIsStored() throws Exception {
        // 1.Arrange — a text file declared as such

        // 2.Act
        final MockHttpServletResponse response = put(
                WITHOUT_PICTURE, basic(WITHOUT_PICTURE), "text/plain", "hello".getBytes());

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, response.getStatus());
        assertNull(jdbcTemplate.queryForObject(
                "SELECT profile_picture_id FROM users WHERE email = ?", Long.class, WITHOUT_PICTURE));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "es|El archivo que subiste está vacío.",
        "en|The uploaded file is empty."
    })
    void testAnEmptyBodyIsRejectedWithTheEmptyFileMessage(final String language, final String message)
            throws Exception {
        // 1.Arrange — an image type with no bytes

        // 2.Act
        final MockHttpServletResponse response = api.put(
                picture(WITHOUT_PICTURE), "image/png", new byte[0], null, basic(WITHOUT_PICTURE),
                request -> request.addHeader("Accept-Language", language));

        // 3.Assert
        final String answer = response.getContentAsString(StandardCharsets.UTF_8);
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(answer.contains(message), answer);
        assertTrue(answer.contains("\"field\":\"body\""), answer);
    }

    @Test
    void testUploadingIsUnauthorizedWithoutASession() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = put(WITHOUT_PICTURE, null, "image/png", png(4, 4));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {STRANGER, ADMIN})
    void testUploadingForAnotherUserIsForbiddenAndStoresNothing(final String viewer) throws Exception {
        // 1.Arrange — someone else puts a picture on WITHOUT_PICTURE

        // 2.Act
        final MockHttpServletResponse response = put(WITHOUT_PICTURE, basic(viewer), "image/png", png(4, 4));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertNull(jdbcTemplate.queryForObject(
                "SELECT profile_picture_id FROM users WHERE email = ?", Long.class, WITHOUT_PICTURE));
    }

    @Test
    void testTheUserClearsTheirPicture() throws Exception {
        // 1.Arrange — WITH_PICTURE has one

        // 2.Act
        final MockHttpServletResponse response = api.delete(picture(WITH_PICTURE), null, basic(WITH_PICTURE));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertNull(jdbcTemplate.queryForObject(
                "SELECT profile_picture_id FROM users WHERE email = ?", Long.class, WITH_PICTURE));
    }

    @Test
    void testClearingIsUnauthorizedWithoutASession() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.delete(picture(WITH_PICTURE), null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {STRANGER, ADMIN})
    void testClearingThePictureOfAnotherUserIsForbiddenAndKeepsIt(final String viewer) throws Exception {
        // 1.Arrange — someone else clears WITH_PICTURE

        // 2.Act
        final MockHttpServletResponse response = api.delete(picture(WITH_PICTURE), null, basic(viewer));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT profile_picture_id FROM users WHERE email = ?", Long.class, WITH_PICTURE));
    }

    private MockHttpServletResponse put(
            final String email, final String authorization, final String contentType, final byte[] body)
            throws Exception {
        return api.put(picture(email), contentType, body, null, authorization);
    }

    private String picture(final String email) {
        return "/users/" + idOf(email) + "/profile-picture";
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

    private static byte[] png(final int width, final int height) throws Exception {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }
}
