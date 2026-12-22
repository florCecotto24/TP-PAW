package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;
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

import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * {@code /cars/{id}/pictures/{pictureId}} through the real filters down to an in-memory database where the
 * owner has two cars: the first with a photo and then a video, the second with one photo.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarPictureHttpTest {

    private static final String OWNER = "gallery-owner@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PLATE = "PIC001";
    private static final String OTHER_PLATE = "PIC002";
    private static final long PHOTO = 9101;
    private static final long VIDEO = 9102;
    private static final long PHOTO_OF_THE_OTHER_CAR = 9103;
    private static final long MISSING_PICTURE = 999_999;
    private static final byte[] VIDEO_BYTES = {4, 5, 6};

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
    private byte[] photoBytes;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Owner', ?, TRUE, DATE '2024-01-01', 'USER')",
                OWNER, passwordEncoder.encode(PASSWORD));
        insertCar(PLATE);
        insertCar(OTHER_PLATE);
        photoBytes = png();
        insertPhoto(PHOTO, PLATE, 1);
        insertVideo(VIDEO, PLATE, 2);
        insertPhoto(PHOTO_OF_THE_OTHER_CAR, OTHER_PLATE, 1);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(
                jdbcTemplate, "car_pictures", "image_variants", "images", "stored_files", "cars", "users");
    }

    @ParameterizedTest
    @CsvSource({"GET," + MISSING_PICTURE, "GET," + PHOTO_OF_THE_OTHER_CAR,
            "DELETE," + MISSING_PICTURE, "DELETE," + PHOTO_OF_THE_OTHER_CAR})
    void testAPictureTheCarDoesNotHaveIsNotFoundWithItsOwnMessage(final String verb, final long pictureId)
            throws Exception {
        // 1.Arrange — no picture has the first id, and the second belongs to the owner's other car

        // 2.Act
        final MockHttpServletResponse response =
                api.send(verb, picture(pictureId), null, null, null, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        final String answer = response.getContentAsString(StandardCharsets.UTF_8);
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertTrue(answer.contains("car.picture.notFound"), answer);
    }

    @Test
    void testDeletingThroughAnotherCarKeepsThePicture() throws Exception {
        // 1.Arrange — the photo of the owner's other car

        // 2.Act
        api.delete(picture(PHOTO_OF_THE_OTHER_CAR), null, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(1, JdbcTestUtils.countRowsInTableWhere(
                jdbcTemplate, "car_pictures", "id = " + PHOTO_OF_THE_OTHER_CAR));
    }

    private String picture(final long pictureId) {
        return "/cars/" + carId(PLATE) + "/pictures/" + pictureId;
    }

    private long carId(final String plate) {
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, plate);
    }

    private void insertCar(final String plate) {
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain)"
                        + " SELECT id, ?, 'MANUAL', 'GASOLINE' FROM users WHERE email = ?",
                plate, OWNER);
    }

    private void insertPhoto(final long pictureId, final String plate, final int displayOrder) {
        jdbcTemplate.update(
                "INSERT INTO images (id, image_name, content_type, byte_array) VALUES (?, 'photo', 'image/png', ?)",
                pictureId, photoBytes);
        jdbcTemplate.update(
                "INSERT INTO car_pictures (id, car_id, image_id, display_order, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                pictureId, carId(plate), pictureId, displayOrder);
    }

    private void insertVideo(final long pictureId, final String plate, final int displayOrder) {
        jdbcTemplate.update(
                "INSERT INTO stored_files (id, uploader_user_id, file_name, content_type, byte_array, size_bytes,"
                        + " created_at) SELECT ?, id, 'clip.mp4', 'video/mp4', ?, ?, CURRENT_TIMESTAMP"
                        + " FROM users WHERE email = ?",
                pictureId, VIDEO_BYTES, VIDEO_BYTES.length, OWNER);
        jdbcTemplate.update(
                "INSERT INTO car_pictures (id, car_id, stored_file_id, display_order, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                pictureId, carId(plate), pictureId, displayOrder);
    }

    private static byte[] png() throws Exception {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }
}
