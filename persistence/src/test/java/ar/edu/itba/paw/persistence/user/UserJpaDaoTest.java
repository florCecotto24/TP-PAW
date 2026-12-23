package ar.edu.itba.paw.persistence.user;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Map;

import javax.persistence.EntityManager;
import javax.persistence.OptimisticLockException;
import javax.persistence.PersistenceContext;
import javax.persistence.PersistenceException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.models.dto.Page;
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
        final long userId = insertAccount("rename@test.com", UserRole.USER);

        // 2.Act
        dao.updateUserName(userId, "New", "Surname");
        em.flush();

        // 3.Assert
        final String forename = jdbcTemplate.queryForObject(
                "SELECT forename FROM users WHERE id = ?", String.class, userId);
        final String surname = jdbcTemplate.queryForObject(
                "SELECT surname FROM users WHERE id = ?", String.class, userId);
        Assertions.assertEquals("New", forename);
        Assertions.assertEquals("Surname", surname);
    }

    @Test
    void testAnUpdateIncrementsTheRowVersion() {
        // 1.Arrange
        final long userId = insertAccount("version@test.com", UserRole.USER);

        // 2.Act
        dao.updateUserName(userId, "New", "Name");
        em.flush();

        // 3.Assert
        Assertions.assertEquals(1L, jdbcTemplate.queryForObject(
                "SELECT version FROM users WHERE id = ?", Long.class, userId));
    }

    @Test
    void testAWriteBasedOnAStaleCopyIsRejected() {
        // 1.Arrange — the user is loaded, then another request changes the row and commits
        final long userId = insertAccount("stale@test.com", UserRole.USER);
        em.find(User.class, userId);
        jdbcTemplate.update(
                "UPDATE users SET about = 'theirs', version = version + 1 WHERE id = ?", userId);
        dao.updateUserName(userId, "Mine", "Name");

        // 2.Act / 3.Assert — the stale write does not overwrite their change
        Assertions.assertThrows(OptimisticLockException.class, () -> em.flush());
    }

    @Test
    void testUpdatePasswordHashBumpsPasswordVersion() {
        // 1.Arrange — a fresh account starts at password version 0.
        final long userId = insertAccount("pwd@test.com", UserRole.USER);

        // 2.Act
        dao.updatePasswordHash(userId, "NEW_HASH");
        em.flush();

        // 3.Assert
        final String hash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?", String.class, userId);
        final Integer version = jdbcTemplate.queryForObject(
                "SELECT password_version FROM users WHERE id = ?", Integer.class, userId);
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
    void testUpdateLicenseDocumentRejectsAFileThatIsAlreadyTheLicenseOfAnotherUser() {
        // 1.Arrange
        final long holderId = insertUser("holder@test.com", null);
        final long otherId = insertUser("other@test.com", null);
        final long fileId = insertStoredFile(holderId, "license.pdf");
        jdbcTemplate.update("UPDATE users SET license_file_id = ? WHERE id = ?", fileId, holderId);

        // 2.Act / 3.Assert
        Assertions.assertThrows(PersistenceException.class, () -> {
            dao.updateLicenseDocument(otherId, fileId, false);
            em.flush();
        });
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
        final long userId = insertAccount("lock@test.com", UserRole.USER);
        em.find(User.class, userId);
        jdbcTemplate.update("UPDATE users SET forename = ? WHERE id = ?", "After", userId);

        // 2. Act
        final User locked = dao.getUserByIdForUpdate(userId).orElseThrow();

        // 3. Assert — the locking read sees the current row, not the stale cached value.
        Assertions.assertEquals("After", locked.getForename());
    }

    @Test
    void testIsBlockedReadsABlockMadeAfterTheUserWasLoaded() {
        // 1. Arrange — the user is in the persistence context; an admin blocks them in another request
        final long userId = insertAccount("blocked-later@test.com", UserRole.USER);
        em.find(User.class, userId);
        jdbcTemplate.update("UPDATE users SET blocked = TRUE, block_reason = 'ADMIN' WHERE id = ?", userId);

        // 2. Act
        final boolean blocked = dao.isBlocked(userId);

        // 3. Assert — the in-memory copy still says false; the database says true
        Assertions.assertTrue(blocked);
    }

    @Test
    void testFindRolesForUserReadsADemotionMadeAfterTheUserWasLoaded() {
        // 1. Arrange — the admin is in the persistence context; another request demotes them
        final long adminId = insertAccount("demoted@test.com", UserRole.ADMIN);
        em.find(User.class, adminId);
        jdbcTemplate.update("UPDATE users SET user_role = 'USER' WHERE id = ?", adminId);

        // 2. Act
        final List<UserRole> roles = dao.findRolesForUser(adminId);

        // 3. Assert
        Assertions.assertEquals(List.of(UserRole.USER), roles);
    }

    @Test
    void testCountAdminsLeavesOutRegularUsersAndDeletedAdmins() {
        // 1. Arrange
        final long before = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE user_role = 'ADMIN' AND deleted_at IS NULL", Long.class);
        insertAccount("live-admin@test.com", UserRole.ADMIN);
        final long deletedId = insertAccount("gone-admin@test.com", UserRole.ADMIN);
        insertAccount("plain@test.com", UserRole.USER);
        jdbcTemplate.update("UPDATE users SET deleted_at = CURRENT_TIMESTAMP WHERE id = ?", deletedId);

        // 2. Act
        final long admins = dao.countAdmins();

        // 3. Assert
        Assertions.assertEquals(before + 1, admins);
    }

    @Test
    void testFindPasswordVersionReadsAResetMadeAfterTheUserWasLoaded() {
        // 1. Arrange
        final long userId = insertAccount("reset-later@test.com", UserRole.USER);
        em.find(User.class, userId);
        jdbcTemplate.update("UPDATE users SET password_version = 7 WHERE id = ?", userId);

        // 2. Act
        final Optional<Integer> version = dao.findPasswordVersion(userId);

        // 3. Assert
        Assertions.assertEquals(Optional.of(7), version);
    }

    @Test
    void testFindPasswordVersionIsEmptyForAMissingUser() {
        // 1. Arrange
        final long missingId = 987_654L;

        // 2. Act
        final Optional<Integer> version = dao.findPasswordVersion(missingId);

        // 3. Assert
        Assertions.assertTrue(version.isEmpty());
    }

    @Test
    void testFindRolesForUserIsEmptyForAMissingUser() {
        // 1. Arrange
        final long missingId = 987_654L;

        // 2. Act
        final List<UserRole> roles = dao.findRolesForUser(missingId);

        // 3. Assert
        Assertions.assertTrue(roles.isEmpty());
    }

    @Test
    void testIsBlockedIsFalseForAMissingUser() {
        // 1. Arrange
        final long missingId = 987_654L;

        // 2. Act
        final boolean blocked = dao.isBlocked(missingId);

        // 3. Assert
        Assertions.assertFalse(blocked);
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

    @Test
    void testMarkDeletedAnonymizesTheRowAndMovesTheCredentialsEpoch() {
        // 1.Arrange — a live account with every personal field filled.
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since, password_hash, password_version,"
                        + " phone_number, birth_date, about, cbu, latest_locale)"
                        + " VALUES (?, 'Ada', 'Lovelace', CURRENT_DATE, 'OLD_HASH', 3,"
                        + " '1155554444', DATE '1990-05-01', 'About me', '0000003100010000000001', 'es')",
                "leaving@test.com");
        final long userId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "leaving@test.com");
        final OffsetDateTime deletedAt = OffsetDateTime.parse("2026-12-18T12:00:00Z");

        // 2.Act
        dao.markDeleted(userId, deletedAt, "UNUSABLE_HASH");
        em.flush();

        // 3.Assert
        final Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM users WHERE id = ?", userId);
        Assertions.assertEquals("deleted-" + userId + "@invalid", row.get("EMAIL"));
        Assertions.assertEquals(User.DELETED_FORENAME, row.get("FORENAME"));
        Assertions.assertEquals(User.DELETED_SURNAME, row.get("SURNAME"));
        Assertions.assertEquals("UNUSABLE_HASH", row.get("PASSWORD_HASH"));
        Assertions.assertEquals(4, ((Number) row.get("PASSWORD_VERSION")).intValue());
        Assertions.assertNull(row.get("PHONE_NUMBER"));
        Assertions.assertNull(row.get("BIRTH_DATE"));
        Assertions.assertNull(row.get("ABOUT"));
        Assertions.assertNull(row.get("CBU"));
        Assertions.assertNull(row.get("LATEST_LOCALE"));
        Assertions.assertNotNull(row.get("DELETED_AT"));
    }

    @Test
    void testMarkDeletedIsANoOpForAnUnknownId() {
        // 1.Arrange
        final long unknownId = 999_999L;

        // 2.Act
        dao.markDeleted(unknownId, OffsetDateTime.now(), "UNUSABLE_HASH");
        em.flush();

        // 3.Assert
        final Integer rows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE id = ?", Integer.class, unknownId);
        Assertions.assertEquals(0, rows);
    }

    @Test
    void testFindByEmailSkipsADeletedAccount() {
        // 1.Arrange — a deleted row that still carries a normal address (written by hand, as a script would).
        insertDeletedUser("ghost@test.com");

        // 2.Act
        final boolean found = dao.findByEmail("ghost@test.com").isPresent();

        // 3.Assert
        Assertions.assertFalse(found);
    }

    @Test
    void testFindByEmailForAuthenticationSkipsADeletedAccount() {
        // 1.Arrange — a deleted row that still carries a normal address (written by hand, as a script would).
        insertDeletedUser("ghost@test.com");

        // 2.Act
        final boolean found = dao.findByEmailForAuthentication("ghost@test.com").isPresent();

        // 3.Assert
        Assertions.assertFalse(found);
    }

    @Test
    void testFindUsersPaginatedLeavesDeletedAccountsOut() {
        // 1.Arrange
        final long liveId = insertUser("live@test.com", null);
        insertDeletedUser("ghost@test.com");

        // 2.Act
        final Page<User> page = dao.findUsersPaginated(0, 10, null, null, null);

        // 3.Assert
        Assertions.assertEquals(1L, page.getTotalItems());
        Assertions.assertEquals(List.of(liveId), page.getContent().stream().map(User::getId).toList());
    }

    @Test
    void testFindUsersPaginatedMatchesAnUnderscoreLiterally() {
        // 1.Arrange — unescaped, `_` would match any character and find both
        final long underscoreId = insertUser("ana_b@test.com", null);
        insertUser("anaxb@test.com", null);

        // 2.Act
        final Page<User> page = dao.findUsersPaginated(0, 10, null, null, "ana_b");

        // 3.Assert
        Assertions.assertEquals(List.of(underscoreId), page.getContent().stream().map(User::getId).toList());
    }

    @Test
    void testFindUsersPaginatedMatchesAPercentSignLiterally() {
        // 1.Arrange
        insertUser("plain@test.com", null);

        // 2.Act
        final Page<User> page = dao.findUsersPaginated(0, 10, null, null, "%");

        // 3.Assert
        Assertions.assertEquals(0L, page.getTotalItems());
    }

    @Test
    void testFindUsersPaginatedFiltersBlockedAccounts() {
        // 1.Arrange
        final long blockedId = insertUser("blocked@test.com", UserBlockReason.ADMIN);
        insertUser("active@test.com", null);

        // 2.Act
        final Page<User> page = dao.findUsersPaginated(0, 10, Boolean.TRUE, null, null);

        // 3.Assert
        Assertions.assertEquals(1L, page.getTotalItems());
        Assertions.assertEquals(List.of(blockedId), page.getContent().stream().map(User::getId).toList());
    }

    @Test
    void testFindUsersPaginatedFiltersUnblockedAccounts() {
        // 1.Arrange
        insertUser("blocked@test.com", UserBlockReason.ADMIN);
        final long activeId = insertUser("active@test.com", null);

        // 2.Act
        final Page<User> page = dao.findUsersPaginated(0, 10, Boolean.FALSE, null, null);

        // 3.Assert
        Assertions.assertEquals(1L, page.getTotalItems());
        Assertions.assertEquals(List.of(activeId), page.getContent().stream().map(User::getId).toList());
    }

    @ParameterizedTest
    @EnumSource(UserRole.class)
    void testFindUsersPaginatedFiltersByRole(final UserRole role) {
        // 1.Arrange
        final long adminId = insertAccount("admin@test.com", UserRole.ADMIN);
        final long userId = insertAccount("user@test.com", UserRole.USER);
        final long expectedId = role == UserRole.ADMIN ? adminId : userId;

        // 2.Act
        final Page<User> page = dao.findUsersPaginated(0, 10, null, role, null);

        // 3.Assert
        Assertions.assertEquals(1L, page.getTotalItems());
        Assertions.assertEquals(List.of(expectedId), page.getContent().stream().map(User::getId).toList());
    }

    @Test
    void testTheDatabaseRejectsDeletingAUserWhoOwnsACar() {
        // 1.Arrange
        final long ownerId = insertUser("owner@test.com", null);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, powertrain, transmission) VALUES (?, 'AA123BB', 'GASOLINE', 'MANUAL')",
                ownerId);

        // 2.Act / 3.Assert — ON DELETE RESTRICT: the car, and the history around it, outlive any delete attempt.
        Assertions.assertThrows(DataIntegrityViolationException.class,
                () -> jdbcTemplate.update("DELETE FROM users WHERE id = ?", ownerId));
    }

    @Test
    void testGetUserByIdForUpdateKeepsAnUnflushedChangeOfTheSameTransaction() {
        // 1.Arrange — a row written with SQL, then a change still pending in the persistence context.
        final long userId = insertUser("pending@test.com", null);
        em.find(User.class, userId).setForename("After");

        // 2.Act
        final User locked = dao.getUserByIdForUpdate(userId).orElseThrow();

        // 3.Assert — the re-read does not throw the pending change away.
        Assertions.assertEquals("After", locked.getForename());
        Assertions.assertEquals("After", jdbcTemplate.queryForObject(
                "SELECT forename FROM users WHERE id = ?", String.class, userId));
    }

    @Test
    void testUpdatePhoneNumberPersistsTheNumber() {
        // 1.Arrange
        final long userId = insertAccount("phone@test.com", UserRole.USER);

        // 2.Act
        dao.updatePhoneNumber(userId, "1144445555");
        em.flush();

        // 3.Assert
        Assertions.assertEquals("1144445555", userColumn(userId, "phone_number", String.class));
    }

    @Test
    void testUpdateBirthDatePersistsTheDate() {
        // 1.Arrange
        final long userId = insertAccount("birth@test.com", UserRole.USER);

        // 2.Act
        dao.updateBirthDate(userId, LocalDate.of(1995, 4, 20));
        em.flush();

        // 3.Assert
        Assertions.assertEquals(LocalDate.of(1995, 4, 20), userColumn(userId, "birth_date", LocalDate.class));
    }

    @Test
    void testUpdateAboutPersistsTheText() {
        // 1.Arrange
        final long userId = insertAccount("about@test.com", UserRole.USER);

        // 2.Act
        dao.updateAbout(userId, "Road trips");
        em.flush();

        // 3.Assert
        Assertions.assertEquals("Road trips", userColumn(userId, "about", String.class));
    }

    @Test
    void testUpdateCbuPersistsTheNumber() {
        // 1.Arrange
        final long userId = insertAccount("cbu@test.com", UserRole.USER);

        // 2.Act
        dao.updateCbu(userId, "0000000000000000000001");
        em.flush();

        // 3.Assert
        Assertions.assertEquals("0000000000000000000001", userColumn(userId, "cbu", String.class));
    }

    @Test
    void testUpdateProfilePictureIdPersistsTheImage() {
        // 1.Arrange
        final long userId = insertAccount("picture@test.com", UserRole.USER);
        final long imageId = insertImage("me.jpg");

        // 2.Act
        dao.updateProfilePictureId(userId, imageId);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(imageId, userColumn(userId, "profile_picture_id", Long.class));
    }

    @Test
    void testUpdateProfilePictureIdWithNullRemovesTheImage() {
        // 1.Arrange
        final long userId = insertAccount("no-picture@test.com", UserRole.USER);
        jdbcTemplate.update("UPDATE users SET profile_picture_id = ? WHERE id = ?", insertImage("old.jpg"), userId);

        // 2.Act
        dao.updateProfilePictureId(userId, null);
        em.flush();

        // 3.Assert
        Assertions.assertNull(userColumn(userId, "profile_picture_id", Long.class));
    }

    @Test
    void testUpdateEmailValidatedPersistsTheFlag() {
        // 1.Arrange
        final long userId = insertAccount("verified@test.com", UserRole.USER);

        // 2.Act
        dao.updateEmailValidated(userId, true);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(true, userColumn(userId, "email_validated", Boolean.class));
    }

    @Test
    void testUpdateLatestLocalePersistsTheTag() {
        // 1.Arrange
        final long userId = insertAccount("locale@test.com", UserRole.USER);

        // 2.Act
        dao.updateLatestLocale(userId, "en");
        em.flush();

        // 3.Assert
        Assertions.assertEquals("en", userColumn(userId, "latest_locale", String.class));
    }

    @Test
    void testUpdateUserRoleAndGrantorPersistsTheRole() {
        // 1.Arrange
        final long userId = insertAccount("promoted@test.com", UserRole.USER);
        final long adminId = insertAccount("grantor@test.com", UserRole.ADMIN);

        // 2.Act
        dao.updateUserRoleAndGrantor(userId, UserRole.ADMIN, adminId);
        em.flush();

        // 3.Assert
        Assertions.assertEquals("ADMIN", userColumn(userId, "user_role", String.class));
    }

    @Test
    void testUpdateUserRoleAndGrantorPersistsWhoGaveTheRole() {
        // 1.Arrange
        final long userId = insertAccount("promoted@test.com", UserRole.USER);
        final long adminId = insertAccount("grantor@test.com", UserRole.ADMIN);

        // 2.Act
        dao.updateUserRoleAndGrantor(userId, UserRole.ADMIN, adminId);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(adminId, userColumn(userId, "role_assigned_by", Long.class));
    }

    @Test
    void testUpdateIdentityValidatedPersistsTheFlag() {
        // 1.Arrange
        final long userId = insertAccount("identity@test.com", UserRole.USER);

        // 2.Act
        dao.updateIdentityValidated(userId, true);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(true, userColumn(userId, "identity_validated", Boolean.class));
    }

    @Test
    void testUpdateIdentityDocumentPersistsTheFile() {
        // 1.Arrange
        final long userId = insertAccount("identity@test.com", UserRole.USER);
        final long fileId = insertStoredFile(userId, "identity.pdf");

        // 2.Act
        dao.updateIdentityDocument(userId, fileId, true);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(fileId, userColumn(userId, "identity_file_id", Long.class));
    }

    @Test
    void testClearIdentityDocumentRemovesTheFile() {
        // 1.Arrange
        final long userId = insertAccount("identity@test.com", UserRole.USER);
        final long fileId = insertStoredFile(userId, "identity.pdf");
        jdbcTemplate.update(
                "UPDATE users SET identity_file_id = ?, identity_validated = TRUE WHERE id = ?", fileId, userId);

        // 2.Act
        dao.clearIdentityDocument(userId);
        em.flush();

        // 3.Assert
        Assertions.assertNull(userColumn(userId, "identity_file_id", Long.class));
    }

    @Test
    void testClearIdentityDocumentDropsItsValidation() {
        // 1.Arrange
        final long userId = insertAccount("identity@test.com", UserRole.USER);
        final long fileId = insertStoredFile(userId, "identity.pdf");
        jdbcTemplate.update(
                "UPDATE users SET identity_file_id = ?, identity_validated = TRUE WHERE id = ?", fileId, userId);

        // 2.Act
        dao.clearIdentityDocument(userId);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(false, userColumn(userId, "identity_validated", Boolean.class));
    }

    @Test
    void testUpdateLicenseValidatedPersistsTheFlag() {
        // 1.Arrange
        final long userId = insertAccount("license@test.com", UserRole.USER);

        // 2.Act
        dao.updateLicenseValidated(userId, true);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(true, userColumn(userId, "license_validated", Boolean.class));
    }

    @Test
    void testUpdateLicenseDocumentPersistsTheFile() {
        // 1.Arrange
        final long userId = insertAccount("license@test.com", UserRole.USER);
        final long fileId = insertStoredFile(userId, "license.pdf");

        // 2.Act
        dao.updateLicenseDocument(userId, fileId, true);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(fileId, userColumn(userId, "license_file_id", Long.class));
    }

    @Test
    void testClearLicenseDocumentRemovesTheFile() {
        // 1.Arrange
        final long userId = insertAccount("license@test.com", UserRole.USER);
        final long fileId = insertStoredFile(userId, "license.pdf");
        jdbcTemplate.update(
                "UPDATE users SET license_file_id = ?, license_validated = TRUE WHERE id = ?", fileId, userId);

        // 2.Act
        dao.clearLicenseDocument(userId);
        em.flush();

        // 3.Assert
        Assertions.assertNull(userColumn(userId, "license_file_id", Long.class));
    }

    @Test
    void testClearLicenseDocumentDropsItsValidation() {
        // 1.Arrange
        final long userId = insertAccount("license@test.com", UserRole.USER);
        final long fileId = insertStoredFile(userId, "license.pdf");
        jdbcTemplate.update(
                "UPDATE users SET license_file_id = ?, license_validated = TRUE WHERE id = ?", fileId, userId);

        // 2.Act
        dao.clearLicenseDocument(userId);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(false, userColumn(userId, "license_validated", Boolean.class));
    }

    private <T> T userColumn(final long userId, final String column, final Class<T> type) {
        return jdbcTemplate.queryForObject("SELECT " + column + " FROM users WHERE id = ?", type, userId);
    }

    private long insertImage(final String name) {
        jdbcTemplate.update(
                "INSERT INTO images (image_name, content_type, byte_array) VALUES (?, 'image/jpeg', ?)",
                name, new byte[] {1});
        return jdbcTemplate.queryForObject("SELECT id FROM images WHERE image_name = ?", Long.class, name);
    }

    private void insertDeletedUser(final String email) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since, deleted_at)"
                        + " VALUES (?, 'Deleted', 'user', CURRENT_DATE, CURRENT_TIMESTAMP)",
                email);
    }

    private long insertUser(final String email, final UserBlockReason blockReason) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since, blocked, block_reason)"
                        + " VALUES (?, ?, ?, CURRENT_DATE, ?, ?)",
                email, "Ada", "Lovelace", blockReason != null, blockReason == null ? null : blockReason.name());
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private long insertAccount(final String email, final UserRole role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since, password_hash, user_role)"
                        + " VALUES (?, 'Ada', 'Lovelace', CURRENT_DATE, 'HASH', ?)",
                email, role.name());
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private Boolean blockedOf(final long userId) {
        return jdbcTemplate.queryForObject("SELECT blocked FROM users WHERE id = ?", Boolean.class, userId);
    }

    private String blockReasonOf(final long userId) {
        return jdbcTemplate.queryForObject("SELECT block_reason FROM users WHERE id = ?", String.class, userId);
    }

    private long insertStoredFile(final long uploaderId, final String fileName) {
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)",
                uploaderId, fileName, "application/pdf", new byte[] {1}, 1);
        return jdbcTemplate.queryForObject("SELECT id FROM stored_files WHERE file_name = ?", Long.class, fileName);
    }
}
