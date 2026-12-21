package ar.edu.itba.paw.webapp.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import javax.imageio.ImageIO;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.jdbc.JdbcTestUtils;

import ar.edu.itba.paw.services.file.ImageVariantBackfillService;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;

/** The backfill builds the copies of the images stored before uploads built them, against the real schema. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long",
        "app.image.variant-backfill-batch-size=1"
})
class ImageVariantBackfillIntegrationTest {

    @Autowired
    private DataSource dataSource;
    @Autowired
    private ImageVariantBackfillService imageVariantBackfillService;

    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void tearDown() {
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "image_variants", "images");
    }

    @Test
    void testAnOldLargeImageGetsBothCopies() throws IOException {
        // 1.Arrange
        final long imageId = insertOldImage(jpeg(2000, 1500));

        // 2.Act
        imageVariantBackfillService.backfillMissingVariants();

        // 3.Assert
        assertEquals(List.of("MEDIUM", "THUMB"), jdbcTemplate.queryForList(
                "SELECT variant_size FROM image_variants WHERE image_id = ? ORDER BY variant_size",
                String.class, imageId));
    }

    @Test
    void testAnOldSmallImageIsCheckedWithoutCopies() throws IOException {
        // 1.Arrange
        final long imageId = insertOldImage(jpeg(100, 80));

        // 2.Act
        imageVariantBackfillService.backfillMissingVariants();

        // 3.Assert
        assertTrue(jdbcTemplate.queryForObject(
                "SELECT variants_checked FROM images WHERE id = ?", Boolean.class, imageId));
    }

    @Test
    void testEveryUncheckedImageIsCheckedAcrossBatches() throws IOException {
        // 1.Arrange
        insertOldImage(jpeg(100, 80));
        insertOldImage(new byte[] {1, 2, 3});
        insertOldImage(jpeg(100, 80));

        // 2.Act
        final int checked = imageVariantBackfillService.backfillMissingVariants();

        // 3.Assert
        assertEquals(3, checked);
    }

    private long insertOldImage(final byte[] data) {
        jdbcTemplate.update(
                "INSERT INTO images (image_name, content_type, byte_array, variants_checked) VALUES (?, ?, ?, FALSE)",
                "old.jpg", "image/jpeg", data);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM images", Long.class);
    }

    private static byte[] jpeg(final int width, final int height) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpeg", out);
        return out.toByteArray();
    }
}
