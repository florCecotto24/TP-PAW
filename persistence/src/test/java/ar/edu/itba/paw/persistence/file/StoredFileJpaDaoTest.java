package ar.edu.itba.paw.persistence.file;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.persistence.config.TestClock;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class StoredFileJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private StoredFileDao dao;

    @Autowired
    private TestClock clock;

    @PersistenceContext
    private EntityManager em;

    private long uploaderId;

    @AfterEach
    void restoreClock() {
        clock.useSystemTime();
    }

    @BeforeEach
    void seedUploader() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "uploader@test.com",
                "Up",
                "Loader");
        uploaderId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "uploader@test.com");
    }

    @Test
    void testCreatePersistsUploaderMetadataAndBytes() {
        // 1. Arrange
        final byte[] payload = new byte[] {10, 11, 12};

        // 2. Act
        final StoredFile created = dao.create(uploaderId, "receipt.pdf", "application/pdf", payload);
        em.flush();

        // 3. Assert
        final Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT uploader_user_id, file_name, content_type, byte_array FROM stored_files WHERE id = ?",
                created.getId());
        Assertions.assertEquals(uploaderId, ((Number) row.get("uploader_user_id")).longValue());
        Assertions.assertEquals("receipt.pdf", row.get("file_name"));
        Assertions.assertEquals("application/pdf", row.get("content_type"));
        Assertions.assertTrue(Arrays.equals(payload, (byte[]) row.get("byte_array")));
    }

    @Test
    void testCreateTakesCreatedAtFromTheInjectedClock() {
        // 1. Arrange
        final Instant now = Instant.parse("2026-03-14T15:09:26Z");
        clock.fixAt(now);

        // 2. Act
        final StoredFile created = dao.create(uploaderId, "doc.pdf", "application/pdf", new byte[] {1});
        em.flush();

        // 3. Assert
        final Timestamp createdAt = jdbcTemplate.queryForObject(
                "SELECT created_at FROM stored_files WHERE id = ?", Timestamp.class, created.getId());
        Assertions.assertEquals(now, createdAt.toInstant());
    }

    @Test
    void testDeleteByIdRemovesPersistedRow() {
        // 1. Arrange
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)",
                uploaderId, "gone.pdf", "application/pdf", new byte[] {9}, 1L);
        final long id = jdbcTemplate.queryForObject(
                "SELECT id FROM stored_files WHERE file_name = ?", Long.class, "gone.pdf");

        // 2. Act
        final boolean removed = dao.deleteById(id);
        em.flush();

        // 3. Assert
        Assertions.assertTrue(removed);
        final Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stored_files WHERE id = ?", Integer.class, id);
        Assertions.assertEquals(0, count);
    }

    @Test
    void testDeleteByIdWhenMissingReturnsFalse() {
        // 1. Arrange / 2. Act / 3. Assert
        Assertions.assertFalse(dao.deleteById(9_999_999L));
    }
}
