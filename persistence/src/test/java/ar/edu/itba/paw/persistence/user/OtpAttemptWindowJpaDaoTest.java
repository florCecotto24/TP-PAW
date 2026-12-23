package ar.edu.itba.paw.persistence.user;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.jdbc.JdbcTestUtils;

import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class OtpAttemptWindowJpaDaoTest extends DaoIntegrationTestSupport {

    private static final String KEY = "otp@test.com";
    private static final String OTHER_KEY = "other@test.com";
    private static final Duration LOCKOUT = Duration.ofMinutes(15);
    private static final Instant NOW = Instant.parse("2026-01-10T12:00:00Z");

    @Autowired
    private OtpAttemptWindowDao dao;

    @PersistenceContext
    private EntityManager em;

    @Test
    void testFindByEmailKeyReadsTheStoredFailures() {
        // 1.Arrange
        insertWindow(KEY, 6, NOW.minus(5, ChronoUnit.MINUTES));

        // 2.Act
        final Optional<OtpAttemptWindow> window = dao.findByEmailKey(KEY);

        // 3.Assert
        Assertions.assertEquals(6, window.orElseThrow().getFailures());
    }

    @Test
    void testFindByEmailKeyIsEmptyWithoutAWindow() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertTrue(dao.findByEmailKey(KEY).isEmpty());
    }

    @Test
    void testRegisterFailureOpensTheWindowOnTheFirstFailure() {
        // 1.Arrange / 2.Act
        dao.registerFailure(KEY, NOW, LOCKOUT);
        em.flush();

        // 3.Assert
        assertStoredWindow(1, NOW);
    }

    @Test
    void testRegisterFailureAddsOneAndKeepsTheStartOfACurrentWindow() {
        // 1.Arrange
        final Instant start = NOW.minus(5, ChronoUnit.MINUTES);
        insertWindow(KEY, 1, start);

        // 2.Act
        dao.registerFailure(KEY, NOW, LOCKOUT);
        em.flush();

        // 3.Assert
        assertStoredWindow(2, start);
    }

    @Test
    void testRegisterFailureReopensAnExpiredWindowAtOne() {
        // 1.Arrange
        insertWindow(KEY, 7, NOW.minus(16, ChronoUnit.MINUTES));

        // 2.Act
        dao.registerFailure(KEY, NOW, LOCKOUT);
        em.flush();

        // 3.Assert
        assertStoredWindow(1, NOW);
    }

    @Test
    void testRegisterFailureReturnsTheResultingWindow() {
        // 1.Arrange
        insertWindow(KEY, 3, NOW.minus(5, ChronoUnit.MINUTES));

        // 2.Act
        final OtpAttemptWindow window = dao.registerFailure(KEY, NOW, LOCKOUT);

        // 3.Assert
        Assertions.assertEquals(4, window.getFailures());
    }

    @Test
    void testRegisterFailureCountsOnTheStoredRowWhenTheLoadedWindowIsStale() {
        // 1.Arrange
        final Instant start = NOW.minus(5, ChronoUnit.MINUTES);
        insertWindow(KEY, 1, start);
        em.find(OtpAttemptWindow.class, KEY);
        jdbcTemplate.update("UPDATE otp_attempt_windows SET failures = 5 WHERE email_key = ?", KEY);

        // 2.Act
        dao.registerFailure(KEY, NOW, LOCKOUT);
        em.flush();

        // 3.Assert
        assertStoredWindow(6, start);
    }

    @Test
    void testRegisterFailureOpensANewWindowWhenTheLoadedOneWasDeleted() {
        // 1.Arrange
        insertWindow(KEY, 3, NOW.minus(5, ChronoUnit.MINUTES));
        em.find(OtpAttemptWindow.class, KEY);
        jdbcTemplate.update("DELETE FROM otp_attempt_windows WHERE email_key = ?", KEY);

        // 2.Act
        dao.registerFailure(KEY, NOW, LOCKOUT);
        em.flush();

        // 3.Assert
        assertStoredWindow(1, NOW);
    }

    @Test
    void testRegisterFailureLeavesOtherKeysUntouched() {
        // 1.Arrange
        insertWindow(OTHER_KEY, 4, NOW);

        // 2.Act
        dao.registerFailure(KEY, NOW, LOCKOUT);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(1, JdbcTestUtils.countRowsInTableWhere(
                jdbcTemplate, "otp_attempt_windows", "email_key = '" + OTHER_KEY + "' AND failures = 4"));
    }

    @Test
    void testDeleteByEmailKeyDeletesOnlyThatWindow() {
        // 1.Arrange
        insertWindow(KEY, 3, NOW);
        insertWindow(OTHER_KEY, 4, NOW);

        // 2.Act
        dao.deleteByEmailKey(KEY);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(List.of(OTHER_KEY),
                jdbcTemplate.queryForList("SELECT email_key FROM otp_attempt_windows", String.class));
    }

    @Test
    void testDeleteByEmailKeyDoesNothingWhenTheLoadedWindowIsAlreadyGone() {
        // 1.Arrange
        insertWindow(KEY, 1, NOW);
        em.find(OtpAttemptWindow.class, KEY);
        jdbcTemplate.update("DELETE FROM otp_attempt_windows WHERE email_key = ?", KEY);

        // 2.Act / 3.Assert
        Assertions.assertDoesNotThrow(() -> {
            dao.deleteByEmailKey(KEY);
            em.flush();
        });
    }

    @Test
    void testDeleteStartedBeforeRemovesTheWindowsOpenedBeforeTheCutoffOnly() {
        // 1.Arrange
        insertWindow(KEY, 3, NOW.minus(61, ChronoUnit.MINUTES));
        insertWindow(OTHER_KEY, 4, NOW.minus(10, ChronoUnit.MINUTES));
        insertWindow("reset:" + KEY, 5, NOW.minus(30, ChronoUnit.MINUTES));

        // 2.Act
        final int deleted = dao.deleteStartedBefore(OtpAttemptWindow.latestExpiredStart(NOW, Duration.ofHours(1)));
        em.flush();

        // 3.Assert
        Assertions.assertEquals(1, deleted);
        Assertions.assertEquals(
                List.of("other@test.com", "reset:otp@test.com"),
                jdbcTemplate.queryForList(
                        "SELECT email_key FROM otp_attempt_windows ORDER BY email_key", String.class));
    }


    private void insertWindow(final String key, final int failures, final Instant windowStart) {
        jdbcTemplate.update(
                "INSERT INTO otp_attempt_windows (email_key, failures, window_start) VALUES (?, ?, ?)",
                key, failures, Timestamp.from(windowStart));
    }

    private void assertStoredWindow(final int failures, final Instant windowStart) {
        final Integer storedFailures = jdbcTemplate.queryForObject(
                "SELECT failures FROM otp_attempt_windows WHERE email_key = ?", Integer.class, KEY);
        final Timestamp storedStart = jdbcTemplate.queryForObject(
                "SELECT window_start FROM otp_attempt_windows WHERE email_key = ?", Timestamp.class, KEY);
        Assertions.assertEquals(failures, storedFailures);
        Assertions.assertEquals(windowStart, storedStart.toInstant());
    }
}
