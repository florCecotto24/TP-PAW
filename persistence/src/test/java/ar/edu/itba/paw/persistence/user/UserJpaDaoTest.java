package ar.edu.itba.paw.persistence.user;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class UserJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private UserDao dao;

    @PersistenceContext
    private EntityManager em;

    @Test
    void testCreateUserPersistsNormalizedEmailAndRole() {
        // 1.Arrange — empty users table in rolled-back test transaction.

        // 2.Act
        final User created = dao.createUser(
                "  Test@Example.COM ",
                "Ada",
                "Lovelace",
                "HASH",
                UserRole.USER,
                false,
                null);
        em.flush();

        // 3.Assert — verify via JDBC, not another DAO read.
        final String email = jdbcTemplate.queryForObject(
                "SELECT email FROM users WHERE id = ?", String.class, created.getId());
        final String role = jdbcTemplate.queryForObject(
                "SELECT user_role FROM users WHERE id = ?", String.class, created.getId());
        Assertions.assertEquals("test@example.com", email);
        Assertions.assertEquals("USER", role);
    }

    @Test
    void testUpdateUserNameMutatesForenameAndSurname() {
        // 1.Arrange
        final User created = dao.createUser(
                "rename@test.com", "Old", "Name", "HASH", UserRole.USER, true, null);
        em.flush();

        // 2.Act
        dao.updateUserName(created.getId(), "New", "Surname");
        em.flush();

        // 3.Assert
        final String forename = jdbcTemplate.queryForObject(
                "SELECT forename FROM users WHERE id = ?", String.class, created.getId());
        final String surname = jdbcTemplate.queryForObject(
                "SELECT surname FROM users WHERE id = ?", String.class, created.getId());
        Assertions.assertEquals("New", forename);
        Assertions.assertEquals("Surname", surname);
    }

    @Test
    void testUpdatePasswordHashBumpsPasswordVersion() {
        // 1.Arrange
        final User created = dao.createUser(
                "pwd@test.com", "Ada", "Lovelace", "OLD_HASH", UserRole.USER, true, null);
        em.flush();
        final Integer initial = jdbcTemplate.queryForObject(
                "SELECT password_version FROM users WHERE id = ?", Integer.class, created.getId());
        Assertions.assertEquals(0, initial);

        // 2.Act
        dao.updatePasswordHash(created.getId(), "NEW_HASH");
        em.flush();

        // 3.Assert
        final String hash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?", String.class, created.getId());
        final Integer version = jdbcTemplate.queryForObject(
                "SELECT password_version FROM users WHERE id = ?", Integer.class, created.getId());
        Assertions.assertEquals("NEW_HASH", hash);
        Assertions.assertEquals(1, version);
    }

    @Test
    void testCreateUserPersistsPasswordVersionZero() {
        // 1.Arrange / 2.Act
        final User created = dao.createUser(
                "ver@test.com", "Ada", "Lovelace", "HASH", UserRole.USER, false, null);
        em.flush();

        // 3.Assert
        final Integer version = jdbcTemplate.queryForObject(
                "SELECT password_version FROM users WHERE id = ?", Integer.class, created.getId());
        Assertions.assertEquals(0, version);
    }

    @Test
    void testCreateUserThrowsDataIntegrityViolationWhenTheEmailWasTakenConcurrently() {
        // 1. Arrange — another request already inserted this email (seeded via JdbcTemplate).
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "race@test.com", "First", "Request");

        // 2. Act / 3. Assert — the DAO flushes, so the violation surfaces here, translated by Spring.
        Assertions.assertThrows(DataIntegrityViolationException.class,
                () -> dao.createUser("race@test.com", "Second", "Request", "hash"));
    }

    @Test
    void testTheDatabaseRejectsAnEmailWithUpperCaseLetters() {
        // 1. Arrange — a write that skips EmailNormalizer (raw SQL, as a script or migration would do).
        final String sql = "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)";

        // 2. Act / 3. Assert — the CHECK keeps 'Mixed@Test.com' from coexisting with 'mixed@test.com'.
        Assertions.assertThrows(DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(sql, "Mixed@Test.com", "Mixed", "Case"));
    }

    @Test
    void testGetUserByIdForUpdateRereadsAUserAlreadyLoadedInMemory() {
        // 1. Arrange — the user is cached in the persistence context, then the row changes underneath.
        final User created = dao.createUser("lock@test.com", "Before", "Lock", "hash");
        dao.getUserById(created.getId());
        jdbcTemplate.update("UPDATE users SET forename = ? WHERE id = ?", "After", created.getId());

        // 2. Act
        final User locked = dao.getUserByIdForUpdate(created.getId()).orElseThrow();

        // 3. Assert — the locking read sees the current row, not the stale cached value.
        Assertions.assertEquals("After", locked.getForename());
    }

    @Test
    void testBlockUserPersistsBlockedFlagAndReason() {
        // 1.Arrange
        final long userId = insertUser("block@test.com", null);

        // 2.Act
        dao.blockUser(userId, UserBlockReason.REFUND_OVERDUE);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(Boolean.TRUE, blockedOf(userId));
        Assertions.assertEquals("REFUND_OVERDUE", blockReasonOf(userId));
    }

    @Test
    void testBlockUserReplacesRefundOverdueReasonWithAdmin() {
        // 1.Arrange
        final long userId = insertUser("escalate@test.com", UserBlockReason.REFUND_OVERDUE);

        // 2.Act
        dao.blockUser(userId, UserBlockReason.ADMIN);
        em.flush();

        // 3.Assert
        Assertions.assertEquals("ADMIN", blockReasonOf(userId));
    }

    @Test
    void testUnblockUserClearsBlockedFlagAndReason() {
        // 1.Arrange
        final long userId = insertUser("unblock@test.com", UserBlockReason.ADMIN);

        // 2.Act
        dao.unblockUser(userId);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(Boolean.FALSE, blockedOf(userId));
        Assertions.assertNull(blockReasonOf(userId));
    }

    @Test
    void testUnblockUserIfBlockedForMatchingReasonUnblocks() {
        // 1.Arrange
        final long userId = insertUser("refund-paid@test.com", UserBlockReason.REFUND_OVERDUE);

        // 2.Act
        final boolean unblocked = dao.unblockUserIfBlockedFor(userId, UserBlockReason.REFUND_OVERDUE);
        em.flush();

        // 3.Assert
        Assertions.assertTrue(unblocked);
        Assertions.assertEquals(Boolean.FALSE, blockedOf(userId));
        Assertions.assertNull(blockReasonOf(userId));
    }

    @Test
    void testUnblockUserIfBlockedForOtherReasonKeepsAdminBlock() {
        // 1.Arrange
        final long userId = insertUser("admin-blocked@test.com", UserBlockReason.ADMIN);

        // 2.Act
        final boolean unblocked = dao.unblockUserIfBlockedFor(userId, UserBlockReason.REFUND_OVERDUE);
        em.flush();

        // 3.Assert
        Assertions.assertFalse(unblocked);
        Assertions.assertEquals(Boolean.TRUE, blockedOf(userId));
        Assertions.assertEquals("ADMIN", blockReasonOf(userId));
    }

    private long insertUser(final String email, final UserBlockReason blockReason) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since, blocked, block_reason)"
                        + " VALUES (?, ?, ?, CURRENT_DATE, ?, ?)",
                email, "Ada", "Lovelace", blockReason != null, blockReason == null ? null : blockReason.name());
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private Boolean blockedOf(final long userId) {
        return jdbcTemplate.queryForObject("SELECT blocked FROM users WHERE id = ?", Boolean.class, userId);
    }

    private String blockReasonOf(final long userId) {
        return jdbcTemplate.queryForObject("SELECT block_reason FROM users WHERE id = ?", String.class, userId);
    }
}
