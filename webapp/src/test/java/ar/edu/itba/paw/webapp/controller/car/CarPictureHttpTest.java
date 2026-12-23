package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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
import org.junit.jupiter.params.provider.NullSource;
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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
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
    private static final long SECOND_PHOTO = 9104;
    private static final long MISSING_PICTURE = 999_999;
    private static final byte[] VIDEO_BYTES = {4, 5, 6};
    private static final ObjectMapper JSON = new ObjectMapper();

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
                jdbcTemplate, "car_pictures", "image_variants", "images", "cars", "car_models", "car_brands",
                "stored_files", "users");
    }

    @ParameterizedTest
    @CsvSource({PHOTO + ",0", VIDEO + ",1"})
    void testThePictureJsonIsItsItemOfTheList(final long pictureId, final int position) throws Exception {
        // 1.Arrange — the item of the gallery
        final JsonNode item = JSON.readTree(api.get(
                "/cars/" + carId(PLATE) + "/pictures", VndMediaType.PICTURE_LIST_V1_JSON, null)
                .getContentAsByteArray()).get(position);

        // 2.Act
        final MockHttpServletResponse response =
                api.get(picture(pictureId), VndMediaType.PICTURE_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(VndMediaType.PICTURE_V1_JSON, response.getContentType().split(";")[0]);
        assertEquals(item, JSON.readTree(response.getContentAsByteArray()));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
        "*/*",
        "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8",
        "image/avif,image/webp,image/png,image/svg+xml,image/*;q=0.8,*/*;q=0.5",
        "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8"
    })
    void testABrowserAskingForAnImageGetsTheBytesOfThePhoto(final String accept) throws Exception {
        // 1.Arrange — an <img>, or the photo opened in its own tab

        // 2.Act
        final MockHttpServletResponse response = api.get(picture(PHOTO), accept, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("image/png", response.getContentType());
        assertArrayEquals(photoBytes, response.getContentAsByteArray());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
        "*/*",
        "video/webm,video/ogg,video/*;q=0.9,application/ogg;q=0.7,audio/*;q=0.6,*/*;q=0.5"
    })
    void testABrowserAskingForAVideoGetsTheBytesOfTheVideo(final String accept) throws Exception {
        // 1.Arrange — a <video>

        // 2.Act
        final MockHttpServletResponse response = api.get(picture(VIDEO), accept, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("video/mp4", response.getContentType());
        assertArrayEquals(VIDEO_BYTES, response.getContentAsByteArray());
    }

    @Test
    void testABrowserAsksForAReducedCopyBySize() throws Exception {
        // 1.Arrange — a stored thumbnail, other bytes than the original
        final byte[] thumb = {7, 8, 9};
        insertThumb(thumb);

        // 2.Act
        final MockHttpServletResponse response = api.get(
                picture(PHOTO), "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8", null,
                request -> request.setQueryString("size=thumb"));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertArrayEquals(thumb, response.getContentAsByteArray());
    }

    @Test
    void testTheBytesAreCachedAsImmutableAndVaryByAccept() throws Exception {
        // 1.Arrange — the ETag of a first download
        final String etag = api.get(picture(PHOTO), "*/*", null).getHeader("ETag");

        // 2.Act
        final MockHttpServletResponse response = api.get(
                picture(PHOTO), "*/*", null, request -> request.addHeader("If-None-Match", etag));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_MODIFIED, response.getStatus());
        assertTrue(response.getHeader("Cache-Control").contains("immutable"), response.getHeader("Cache-Control"));
        assertTrue(response.getHeader("Vary").contains("Accept,"), response.getHeader("Vary"));
    }

    @Test
    void testAskingForAnotherVersionOfAPictureIsAnErrorOfTheApi() throws Exception {
        // 1.Arrange — no version of the photo has this ETag

        // 2.Act
        final MockHttpServletResponse response = api.get(
                picture(PHOTO), "*/*", null, request -> request.addHeader("If-Match", "\"other\""));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_PRECONDITION_FAILED, response.getStatus());
        assertTrue(response.getContentAsString().contains("error.preconditionFailed"), response.getContentAsString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/pdf", "image/jpeg", "video/*"})
    void testAClientThatAcceptsNoRepresentationOfAPictureIsNotAcceptable(final String accept) throws Exception {
        // 1.Arrange — the photo is a PNG: nothing else is the metadata nor the bytes

        // 2.Act
        final MockHttpServletResponse response = api.get(picture(PHOTO), accept, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_ACCEPTABLE, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {VndMediaType.PICTURE_V1_JSON, "*/*"})
    void testNeitherRepresentationOfAPausedCarIsSeenWithoutASession(final String accept) throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = 'paused' WHERE plate = ?", PLATE);

        // 2.Act
        final MockHttpServletResponse response = api.get(picture(PHOTO), accept, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testAPictureJsonOfAnotherCarIsNotFound() throws Exception {
        // 1.Arrange — the photo of the owner's other car

        // 2.Act
        final MockHttpServletResponse response =
                api.get(picture(PHOTO_OF_THE_OTHER_CAR), VndMediaType.PICTURE_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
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

    @Test
    void testTheLastPhotoOfAnActiveCarIsNotRemoved() throws Exception {
        // 1.Arrange — the car has one photo and a video, which does not replace it

        // 2.Act
        final MockHttpServletResponse response = deleteAsOwner(PHOTO);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals("car.picture.lastOfActiveCar",
                JSON.readTree(response.getContentAsByteArray()).path("code").asText());
        assertEquals(2, picturesOf(PLATE));
    }

    @Test
    void testAPhotoOfAnActiveCarWithAnotherOneIsRemovedAndTheCarChanges() throws Exception {
        // 1.Arrange
        insertPhoto(SECOND_PHOTO, PLATE, 3);
        jdbcTemplate.update("UPDATE cars SET updated_at = TIMESTAMP '2024-01-01 10:00:00' WHERE plate = ?", PLATE);

        // 2.Act
        final MockHttpServletResponse response = deleteAsOwner(PHOTO);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTableWhere(jdbcTemplate, "car_pictures", "id = " + PHOTO));
        assertEquals(0, JdbcTestUtils.countRowsInTableWhere(
                jdbcTemplate, "cars", "updated_at = TIMESTAMP '2024-01-01 10:00:00'"));
    }

    @Test
    void testTheLastPhotoOfAPausedCarIsRemoved() throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = 'paused' WHERE plate = ?", PLATE);

        // 2.Act
        final MockHttpServletResponse response = deleteAsOwner(PHOTO);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(1, picturesOf(PLATE));
    }

    @Test
    void testAPhotoIsNotAddedToADeactivatedCar() throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = 'deactivated' WHERE plate = ?", PLATE);

        // 2.Act
        final MockHttpServletResponse response = postPhoto();

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals("car.invalidStatusTransition",
                JSON.readTree(response.getContentAsByteArray()).path("code").asText());
        assertEquals(2, picturesOf(PLATE));
    }

    @ParameterizedTest
    @ValueSource(longs = {PHOTO, VIDEO})
    void testNothingIsRemovedFromTheGalleryOfADeactivatedCar(final long pictureId) throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = 'deactivated' WHERE plate = ?", PLATE);

        // 2.Act
        final MockHttpServletResponse response = deleteAsOwner(pictureId);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals(2, picturesOf(PLATE));
    }

    @Test
    void testTheFirstPhotoOfACarThatOnlyLackedItPutsItOnTheMarket() throws Exception {
        // 1.Arrange - the car keeps its video, which is not a photo
        completeAllButPhotos();
        jdbcTemplate.update("DELETE FROM car_pictures WHERE id = ?", PHOTO);
        jdbcTemplate.update("UPDATE cars SET status = 'lack_doc' WHERE plate = ?", PLATE);

        // 2.Act
        final MockHttpServletResponse response = postPhoto();

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertEquals("active", statusOf(PLATE));
    }

    @Test
    void testAPausedCarWithoutPhotosIsNotResumed() throws Exception {
        // 1.Arrange
        completeAllButPhotos();
        jdbcTemplate.update("DELETE FROM car_pictures WHERE id = ?", PHOTO);
        jdbcTemplate.update("UPDATE cars SET status = 'paused' WHERE plate = ?", PLATE);

        // 2.Act
        final MockHttpServletResponse response = api.patch(
                "/cars/" + carId(PLATE), VndMediaType.CAR_V1_JSON, "{\"status\": \"active\"}",
                VndMediaType.CAR_PRIVATE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals("car.picture.lastOfActiveCar",
                JSON.readTree(response.getContentAsByteArray()).path("code").asText());
        assertEquals("paused", statusOf(PLATE));
    }

    @Test
    void testAVideoOfAnActiveCarWithOnePhotoIsRemoved() throws Exception {
        // 1.Arrange — the car has one photo and a video

        // 2.Act
        final MockHttpServletResponse response = deleteAsOwner(VIDEO);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(1, picturesOf(PLATE));
    }

    @ParameterizedTest
    @CsvSource({"7," + HttpServletResponse.SC_CREATED + ",8", "8," + HttpServletResponse.SC_BAD_REQUEST + ",8"})
    void testAGalleryTakesAsManyPhotosAndVideosAsPublishing(
            final int before, final int status, final int after) throws Exception {
        // 1.Arrange — the photo and the video count both
        for (int order = 3; order <= before; order++) {
            insertPhoto(SECOND_PHOTO + order, PLATE, order);
        }

        // 2.Act
        final MockHttpServletResponse response = api.post(
                "/cars/" + carId(PLATE) + "/pictures", "multipart/form-data; boundary=gallery",
                "--gallery\r\nContent-Disposition: form-data; name=\"file\"; filename=\"clip.mp4\"\r\n"
                        + "Content-Type: video/mp4\r\n\r\n\0\0\0\u0018ftypisom\r\n--gallery--\r\n",
                VndMediaType.PICTURE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(status, response.getStatus());
        assertEquals(after, picturesOf(PLATE));
    }

    /** Everything the car needs to be active but its photos. */
    private void completeAllButPhotos() {
        jdbcTemplate.update(
                "UPDATE users SET cbu = ?, identity_file_id = (SELECT MAX(id) FROM stored_files)", "0".repeat(22));
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Fiat', TRUE)");
        jdbcTemplate.update("INSERT INTO car_models (brand_id, name, validated, type)"
                + " SELECT id, 'Cronos', TRUE, 'SEDAN' FROM car_brands");
        jdbcTemplate.update("UPDATE cars SET insurance_file_id = (SELECT MAX(id) FROM stored_files),"
                + " model_id = (SELECT MAX(id) FROM car_models) WHERE plate = ?", PLATE);
    }

    private MockHttpServletResponse postPhoto() throws Exception {
        final ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--gallery\r\nContent-Disposition: form-data; name=\"file\"; filename=\"photo.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
        body.write(photoBytes);
        body.write("\r\n--gallery--\r\n".getBytes(StandardCharsets.ISO_8859_1));
        return api.post(
                "/cars/" + carId(PLATE) + "/pictures", "multipart/form-data; boundary=gallery", body.toByteArray(),
                VndMediaType.PICTURE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private String statusOf(final String plate) {
        return jdbcTemplate.queryForObject("SELECT status FROM cars WHERE plate = ?", String.class, plate);
    }

    private MockHttpServletResponse deleteAsOwner(final long pictureId) throws Exception {
        return api.delete(picture(pictureId), null, ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private int picturesOf(final String plate) {
        return JdbcTestUtils.countRowsInTableWhere(jdbcTemplate, "car_pictures", "car_id = " + carId(plate));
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

    private void insertThumb(final byte[] bytes) {
        jdbcTemplate.update(
                "INSERT INTO image_variants (image_id, variant_size, content_type, byte_array)"
                        + " VALUES (?, 'THUMB', 'image/png', ?)",
                PHOTO, bytes);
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
