package ar.edu.itba.paw.persistence.car;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.car.CarPicture;
import ar.edu.itba.paw.models.dto.car.CarPictureSummary;
import ar.edu.itba.paw.persistence.car.CarPictureDao;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class CarPictureJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private CarPictureDao dao;

    @PersistenceContext
    private EntityManager em;

    private long carId;
    private long imageId;
    private long storedFileId;

    @BeforeEach
    void seedCarAndMedia() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "gallery-owner@test.com",
                "Owner",
                "Test");
        final long ownerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "gallery-owner@test.com");

        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, ?, ?, ?)",
                ownerId,
                "GAL01",
                "manual",
                "gasoline");
        carId = jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, "GAL01");

        jdbcTemplate.update(
                "INSERT INTO images (image_name, content_type, byte_array) VALUES (?, ?, ?)",
                "photo.jpg",
                "image/jpeg",
                new byte[] {1, 2, 3});
        imageId = jdbcTemplate.queryForObject(
                "SELECT id FROM images WHERE image_name = ?", Long.class, "photo.jpg");

        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                ownerId,
                "clip.mp4",
                "video/mp4",
                new byte[] {4, 5, 6},
                3L,
                now);
        storedFileId = jdbcTemplate.queryForObject(
                "SELECT id FROM stored_files WHERE file_name = ?", Long.class, "clip.mp4");
    }

    @Test
    void testCreateCarPicturePersistsImageReference() {
        // 1. Arrange / 2. Act
        final CarPicture created = dao.createCarPicture(carId, imageId, 1);
        em.flush();

        // 3. Assert
        final Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT image_id, stored_file_id, display_order FROM car_pictures WHERE id = ?",
                created.getId());
        Assertions.assertEquals(imageId, ((Number) row.get("image_id")).longValue());
        Assertions.assertNull(row.get("stored_file_id"));
        Assertions.assertEquals(1, ((Number) row.get("display_order")).intValue());
    }

    @Test
    void testCreateCarPictureFromVideoPersistsStoredFileReference() {
        // 1. Arrange / 2. Act
        final CarPicture created = dao.createCarPictureFromVideo(carId, storedFileId, 2);
        em.flush();

        // 3. Assert
        final Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT image_id, stored_file_id, display_order FROM car_pictures WHERE id = ?",
                created.getId());
        Assertions.assertNull(row.get("image_id"));
        Assertions.assertEquals(storedFileId, ((Number) row.get("stored_file_id")).longValue());
        Assertions.assertEquals(2, ((Number) row.get("display_order")).intValue());
    }

    @Test
    void testIsStoredFileInCarGalleryReturnsTrueWhenLinked() {
        // 1. Arrange — seed a gallery picture pointing at the stored file via JdbcTemplate.
        insertCarPictureFromVideo(carId, storedFileId, 1);

        // 2. Act / 3. Assert
        Assertions.assertTrue(dao.isStoredFileInCarGallery(storedFileId));
        Assertions.assertFalse(dao.isStoredFileInCarGallery(storedFileId + 9999));
    }

    @Test
    void testFindCarIdsByImageIdReturnsGalleryOwners() {
        // 1. Arrange
        insertCarPicture(imageId, 1);

        // 2. Act
        final List<Long> carIds = dao.findCarIdsByImageId(imageId);

        // 3. Assert
        Assertions.assertEquals(List.of(carId), carIds);
    }

    @Test
    void testFindCarIdsByImageIdReturnsEmptyForNonGalleryImage() {
        // 1. Arrange / 2. Act
        final List<Long> carIds = dao.findCarIdsByImageId(imageId);

        // 3. Assert
        Assertions.assertTrue(carIds.isEmpty());
    }

    @Test
    void testFindByCarIdOrderByDisplayOrderAscPaginatesInSql() {
        // 1. Arrange — seed three pictures
        insertCarPicture(imageId, 1);
        insertCarPicture(imageId, 2);
        insertCarPicture(imageId, 3);

        // 2. Act
        final List<CarPicture> pageOne = dao.findByCarIdOrderByDisplayOrderAsc(carId, 0, 2);
        final List<CarPicture> pageTwo = dao.findByCarIdOrderByDisplayOrderAsc(carId, 2, 2);

        // 3. Assert
        Assertions.assertEquals(2, pageOne.size());
        Assertions.assertEquals(1, pageTwo.size());
        Assertions.assertEquals(1, pageOne.get(0).getDisplayOrder());
        Assertions.assertEquals(2, pageOne.get(1).getDisplayOrder());
        Assertions.assertEquals(3, pageTwo.get(0).getDisplayOrder());
    }

    @Test
    void testFindSummaryByCarIdAndIdProjectsAPhoto() {
        // 1. Arrange
        insertCarPicture(imageId, 2);
        final long pictureId = pictureIdAt(carId, 2);

        // 2. Act
        final CarPictureSummary summary = dao.findSummaryByCarIdAndId(carId, pictureId).orElseThrow();

        // 3. Assert
        Assertions.assertEquals(pictureId, summary.getId());
        Assertions.assertEquals(carId, summary.getCarId());
        Assertions.assertEquals(2, summary.getDisplayOrder());
        Assertions.assertEquals("image/jpeg", summary.getImageContentType());
        Assertions.assertFalse(summary.isVideo());
    }

    @Test
    void testFindSummaryByCarIdAndIdProjectsAVideo() {
        // 1. Arrange
        insertCarPictureFromVideo(carId, storedFileId, 1);

        // 2. Act
        final CarPictureSummary summary =
                dao.findSummaryByCarIdAndId(carId, pictureIdAt(carId, 1)).orElseThrow();

        // 3. Assert
        Assertions.assertTrue(summary.isVideo());
        Assertions.assertEquals("video/mp4", summary.getStoredFileContentType());
    }

    @Test
    void testFindSummaryByCarIdAndIdIsEmptyForAPictureOfAnotherCar() {
        // 1. Arrange
        insertCarPicture(imageId, 1);
        final long pictureId = pictureIdAt(carId, 1);

        // 2. Act
        final Optional<CarPictureSummary> summary = dao.findSummaryByCarIdAndId(carId + 1, pictureId);

        // 3. Assert
        Assertions.assertTrue(summary.isEmpty());
    }

    @Test
    void testCountByCarIdCountsOnlyThePicturesOfThatCar() {
        // 1. Arrange — two pictures of the car and one of another car of the same owner
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) "
                        + "SELECT owner_id, 'GAL02', transmission, powertrain FROM cars WHERE id = ?",
                carId);
        final long otherCarId = jdbcTemplate.queryForObject(
                "SELECT id FROM cars WHERE plate = ?", Long.class, "GAL02");
        insertCarPicture(imageId, 1);
        insertCarPicture(imageId, 2);
        insertCarPictureFromVideo(otherCarId, storedFileId, 1);

        // 2. Act
        final long count = dao.countByCarId(carId);

        // 3. Assert
        Assertions.assertEquals(2L, count);
    }

    @Test
    void testFindFirstByCarIdOrderByDisplayOrderAscReturnsLowestDisplayOrder() {
        // 1. Arrange — seed two pictures
        insertCarPicture(imageId, 3);
        insertCarPicture(imageId, 1);

        // 2. Act
        final Optional<CarPicture> primary = dao.findFirstByCarIdOrderByDisplayOrderAsc(carId);

        // 3. Assert
        Assertions.assertTrue(primary.isPresent());
        Assertions.assertEquals(1, primary.get().getDisplayOrder());
    }

    @Test
    void testFindMaxDisplayOrderByCarIdReturnsHighestValue() {
        // 1. Arrange — seed two pictures
        insertCarPicture(imageId, 2);
        insertCarPicture(imageId, 5);

        // 2. Act / 3. Assert
        Assertions.assertEquals(Optional.of(5), dao.findMaxDisplayOrderByCarId(carId));
        Assertions.assertTrue(dao.findMaxDisplayOrderByCarId(carId + 9999).isEmpty());
    }

    @Test
    void testFindSummariesByCarIdPaginatesAndResolvesContentTypesWithoutBlobs() {
        // 1. Arrange — two images + one video, out of display order.
        insertCarPicture(imageId, 2);
        insertCarPicture(imageId, 1);
        insertCarPictureFromVideo(carId, storedFileId, 3);

        // 2. Act — first page of 2 (ordered by display_order).
        final List<CarPictureSummary> pageOne = dao.findSummariesByCarIdOrderByDisplayOrderAsc(carId, 0, 2);
        final List<CarPictureSummary> pageTwo = dao.findSummariesByCarIdOrderByDisplayOrderAsc(carId, 2, 2);

        // 3. Assert — order preserved, and image vs video content types resolved from the scalar columns.
        Assertions.assertEquals(2, pageOne.size());
        Assertions.assertEquals(1, pageTwo.size());
        Assertions.assertEquals(1, pageOne.get(0).getDisplayOrder());
        Assertions.assertFalse(pageOne.get(0).isVideo());
        Assertions.assertEquals("image/jpeg", pageOne.get(0).getImageContentType());
        Assertions.assertNull(pageOne.get(0).getStoredFileContentType());

        final CarPictureSummary video = pageTwo.get(0);
        Assertions.assertEquals(3, video.getDisplayOrder());
        Assertions.assertTrue(video.isVideo());
        Assertions.assertEquals("video/mp4", video.getStoredFileContentType());
        Assertions.assertNull(video.getImageContentType());
        Assertions.assertEquals(carId, video.getCarId());
    }

    private long pictureIdAt(final long ownerCarId, final int displayOrder) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM car_pictures WHERE car_id = ? AND display_order = ?",
                Long.class, ownerCarId, displayOrder);
    }

    private void insertCarPicture(final long imageId, final int displayOrder) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO car_pictures (car_id, image_id, display_order, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?)",
                carId, imageId, displayOrder, now, now);
    }

    private void insertCarPictureFromVideo(final long carId, final long storedFileId, final int displayOrder) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO car_pictures (car_id, stored_file_id, display_order, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?)",
                carId, storedFileId, displayOrder, now, now);
    }
}
