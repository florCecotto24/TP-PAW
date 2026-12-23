package ar.edu.itba.paw.persistence.file;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.domain.file.ImageVariant;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class ImageJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private ImageDao dao;

    @PersistenceContext
    private EntityManager em;

    @Test
    void testCreateImagePersistsMetadataAndBytes() {
        // 1. Arrange
        final byte[] payload = new byte[] {9, 8, 7};

        // 2. Act
        final Image created = dao.createImage("avatar.png", "image/png", payload);
        em.flush();

        // 3. Assert
        final Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT image_name, content_type, byte_array FROM images WHERE id = ?",
                created.getId());
        Assertions.assertEquals("avatar.png", row.get("image_name"));
        Assertions.assertEquals("image/png", row.get("content_type"));
        Assertions.assertTrue(Arrays.equals(payload, (byte[]) row.get("byte_array")));
    }

    @Test
    void testDeleteImageRemovesRow() {
        // 1. Arrange
        final long imageId = insertImage();

        // 2. Act
        dao.deleteImage(imageId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                0,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM images WHERE id = ?", Integer.class, imageId));
    }

    private long insertImage() {
        jdbcTemplate.update(
                "INSERT INTO images (image_name, content_type, byte_array) VALUES (?, ?, ?)",
                "car.jpg", "image/jpeg", new byte[] {1, 2, 3});
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM images", Long.class);
    }

    private void insertVariant(final long imageId, final String size, final byte[] data) {
        jdbcTemplate.update(
                "INSERT INTO image_variants (image_id, variant_size, content_type, byte_array) VALUES (?, ?, ?, ?)",
                imageId, size, "image/jpeg", data);
    }

    @Test
    void testCreateVariantPersistsTheReducedCopy() {
        // 1. Arrange
        final long imageId = insertImage();

        // 2. Act
        dao.createVariant(imageId, ImageSize.THUMB, "image/jpeg", new byte[] {5, 5});
        em.flush();

        // 3. Assert
        final byte[] stored = jdbcTemplate.queryForObject(
                "SELECT byte_array FROM image_variants WHERE image_id = ? AND variant_size = 'THUMB'",
                byte[].class, imageId);
        Assertions.assertArrayEquals(new byte[] {5, 5}, stored);
    }

    @Test
    void testFindVariantReturnsTheRequestedSize() {
        // 1. Arrange
        final long imageId = insertImage();
        insertVariant(imageId, "THUMB", new byte[] {1});
        insertVariant(imageId, "MEDIUM", new byte[] {2});

        // 2. Act
        final ImageVariant medium = dao.findVariant(imageId, ImageSize.MEDIUM).orElseThrow();

        // 3. Assert
        Assertions.assertArrayEquals(new byte[] {2}, medium.getData());
    }

    @Test
    void testFindVariantIsEmptyWhenThatSizeWasNotGenerated() {
        // 1. Arrange — only the thumb exists (e.g. the original already fits in medium)
        final long imageId = insertImage();
        insertVariant(imageId, "THUMB", new byte[] {1});

        // 2. Act / 3. Assert
        Assertions.assertTrue(dao.findVariant(imageId, ImageSize.MEDIUM).isEmpty());
    }

    @Test
    void testDeletingAnImageAlsoDeletesItsVariants() {
        // 1. Arrange
        final long imageId = insertImage();
        insertVariant(imageId, "THUMB", new byte[] {1});

        // 2. Act
        dao.deleteImage(imageId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM image_variants WHERE image_id = ?", Integer.class, imageId));
    }

    @Test
    void testCreateImageMarksTheUploadChecked() {
        // 1. Arrange / 2. Act
        final Image created = dao.createImage("new.png", "image/png", new byte[] {1});
        em.flush();

        // 3. Assert
        Assertions.assertTrue(jdbcTemplate.queryForObject(
                "SELECT variants_checked FROM images WHERE id = ?", Boolean.class, created.getId()));
    }

    @Test
    void testFindImageIdsWithUncheckedVariantsAfterSkipsCheckedImages() {
        // 1. Arrange
        final long unchecked = insertImage();
        final long checked = insertImage();
        jdbcTemplate.update("UPDATE images SET variants_checked = TRUE WHERE id = ?", checked);

        // 2. Act
        final var ids = dao.findImageIdsWithUncheckedVariantsAfter(0L, 10);

        // 3. Assert
        Assertions.assertEquals(List.of(unchecked), ids);
    }

    @Test
    void testFindImageIdsWithUncheckedVariantsAfterStartsPastTheCursor() {
        // 1. Arrange
        final long first = insertImage();
        final long second = insertImage();

        // 2. Act
        final var ids = dao.findImageIdsWithUncheckedVariantsAfter(first, 10);

        // 3. Assert
        Assertions.assertEquals(List.of(second), ids);
    }

    @Test
    void testMarkVariantsCheckedWritesOnlyTheFlag() {
        // 1. Arrange — bytes changed behind the loaded entity: an UPDATE of every column would put the old ones back
        final long imageId = insertImage();
        em.find(Image.class, imageId);
        jdbcTemplate.update("UPDATE images SET byte_array = ? WHERE id = ?", new byte[] {4, 5}, imageId);

        // 2. Act
        dao.markVariantsChecked(imageId);
        em.flush();

        // 3. Assert
        Assertions.assertArrayEquals(new byte[] {4, 5}, jdbcTemplate.queryForObject(
                "SELECT byte_array FROM images WHERE id = ?", byte[].class, imageId));
    }

    @Test
    void testMarkVariantsCheckedStoresTheFlag() {
        // 1. Arrange
        final long imageId = insertImage();

        // 2. Act
        dao.markVariantsChecked(imageId);
        em.flush();

        // 3. Assert
        Assertions.assertTrue(jdbcTemplate.queryForObject(
                "SELECT variants_checked FROM images WHERE id = ?", Boolean.class, imageId));
    }
}
