package ar.edu.itba.paw.persistence.user;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.persistence.PersistenceException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.user.PasswordResetCode;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class PasswordResetCodeJpaDaoTest extends DaoIntegrationTestSupport {

    private static final String SALT = "0123456789abcdef0123456789abcdef";
    private static final String DIGEST = "a".repeat(64);
    private static final String OTHER_DIGEST = "b".repeat(64);

    @Autowired
    private PasswordResetCodeDao dao;

    @PersistenceContext
    private EntityManager em;

    private long userId;

    @BeforeEach
    void seedUser() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "prc@test.com", "Prc", "User");
        userId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "prc@test.com");
    }

    @Test
    void testInsertPersistsTheSaltAndTheDigest() {
        // 1.Arrange
        final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        final Instant expires = now.plus(1, ChronoUnit.HOURS);

        // 2.Act
        dao.insert(userId, SALT, DIGEST, expires, now);
        em.flush();

        // 3.Assert — ground truth via JDBC (not another DAO read).
        final Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM password_reset_codes WHERE user_id = ? AND salt = ? AND code = ?",
                Long.class,
                userId,
                SALT,
                DIGEST);
        Assertions.assertEquals(1L, count);
    }

    @Test
    void testHasActiveCodeReturnsTrueForUnexpiredSeededRow() {
        // 1.Arrange
        final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        insertCode(DIGEST, now.plus(1, ChronoUnit.HOURS), now);

        // 2.Act / 3.Assert
        Assertions.assertTrue(dao.hasActiveCode(userId, now.plus(30, ChronoUnit.MINUTES)));
    }

    @Test
    void testFindActiveCodeReturnsTheSaltAndTheDigest() {
        // 1.Arrange
        final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        insertCode(DIGEST, now.plus(1, ChronoUnit.HOURS), now);

        // 2.Act
        final PasswordResetCode found = dao.findActiveCode(userId, now).orElseThrow();

        // 3.Assert
        Assertions.assertEquals(SALT, found.getSalt());
        Assertions.assertEquals(DIGEST, found.getCode());
    }

    @Test
    void testFindActiveCodeIgnoresAnExpiredRow() {
        // 1.Arrange
        final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        insertCode(DIGEST, now.minus(1, ChronoUnit.MINUTES), now.minus(1, ChronoUnit.HOURS));

        // 2.Act / 3.Assert
        Assertions.assertTrue(dao.findActiveCode(userId, now).isEmpty());
    }

    @Test
    void testDeleteIfValidRemovesMatchingUnexpiredCode() {
        // 1.Arrange
        final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        insertCode(DIGEST, now.plus(1, ChronoUnit.HOURS), now);

        // 2.Act
        final boolean deleted = dao.deleteIfValid(userId, DIGEST, now);
        em.flush();

        // 3.Assert
        Assertions.assertTrue(deleted);
        final Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM password_reset_codes WHERE user_id = ? AND code = ?",
                Long.class,
                userId,
                DIGEST);
        Assertions.assertEquals(0L, count);
    }

    @Test
    void testDeleteForUserRemovesAllCodesForUser() {
        // 1.Arrange
        final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        insertCode(DIGEST, now.plus(1, ChronoUnit.HOURS), now);

        // 2.Act
        dao.deleteForUser(userId);
        em.flush();

        // 3.Assert
        final Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM password_reset_codes WHERE user_id = ?",
                Long.class,
                userId);
        Assertions.assertEquals(0L, count);
    }

    @Test
    void testInsertRejectsASecondCodeForTheSameUser() {
        // 1.Arrange
        final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        insertCode(DIGEST, now.plus(1, ChronoUnit.HOURS), now);

        // 2.Act / 3.Assert
        Assertions.assertThrows(PersistenceException.class, () -> {
            dao.insert(userId, SALT, OTHER_DIGEST, now.plus(1, ChronoUnit.HOURS), now);
            em.flush();
        });
    }

    @Test
    void testDeleteExpiredRemovesTheExpiredRowsAndKeepsTheActiveOnes() {
        // 1.Arrange
        final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "other-prc@test.com", "Other", "User");
        final long otherUserId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "other-prc@test.com");
        insertCode(DIGEST, now.minus(1, ChronoUnit.SECONDS), now.minus(5, ChronoUnit.MINUTES));
        jdbcTemplate.update(
                "INSERT INTO password_reset_codes (user_id, salt, code, expires_at, created_at) VALUES (?, ?, ?, ?, ?)",
                otherUserId, SALT, DIGEST, java.sql.Timestamp.from(now.plus(1, ChronoUnit.MINUTES)),
                java.sql.Timestamp.from(now));

        // 2.Act
        final int deleted = dao.deleteExpired(now);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(1, deleted);
        Assertions.assertEquals(0L, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM password_reset_codes WHERE user_id = ?", Long.class, userId));
        Assertions.assertEquals(1L, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM password_reset_codes WHERE user_id = ?", Long.class, otherUserId));
    }

    private void insertCode(final String code, final Instant expiresAt, final Instant createdAt) {
        jdbcTemplate.update(
                "INSERT INTO password_reset_codes (user_id, salt, code, expires_at, created_at) "
                        + "VALUES (?, ?, ?, ?, ?)",
                userId,
                SALT,
                code,
                java.sql.Timestamp.from(expiresAt),
                java.sql.Timestamp.from(createdAt));
    }
}
