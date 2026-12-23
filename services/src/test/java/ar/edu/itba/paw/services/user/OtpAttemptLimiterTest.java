package ar.edu.itba.paw.services.user;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;

import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;
import ar.edu.itba.paw.persistence.user.OtpAttemptWindowDao;

class OtpAttemptLimiterTest {

    private static final String EMAIL = "user@example.com";
    private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");

    @Test
    void testRegisterAttemptAcceptsTheMaximum() {
        // 1.Arrange
        final OtpAttemptLimiter limiter = InMemoryOtpAttempts.limiter(3, Duration.ofMinutes(15));
        limiter.registerAttempt(EMAIL);
        limiter.registerAttempt(EMAIL);

        // 2.Act / 3.Assert
        Assertions.assertDoesNotThrow(() -> limiter.registerAttempt(EMAIL));
    }

    @Test
    void testRegisterAttemptRejectsTheOnePastTheMaximum() {
        // 1.Arrange
        final OtpAttemptLimiter limiter = InMemoryOtpAttempts.limiter(3, Duration.ofMinutes(15));
        limiter.registerAttempt(EMAIL);
        limiter.registerAttempt(EMAIL);
        limiter.registerAttempt(EMAIL);

        // 2.Act / 3.Assert
        Assertions.assertThrows(OtpAttemptsExceededException.class, () -> limiter.registerAttempt(EMAIL));
    }

    @Test
    void testClearResetsWindow() {
        // 1.Arrange
        final OtpAttemptLimiter limiter = InMemoryOtpAttempts.limiter(2, Duration.ofMinutes(15));
        limiter.registerAttempt(EMAIL);
        limiter.registerAttempt(EMAIL);

        // 2.Act
        limiter.clear(EMAIL);

        // 3.Assert
        Assertions.assertDoesNotThrow(() -> limiter.registerAttempt(EMAIL));
    }

    @Test
    void testRegisterAttemptStoresTheAttemptUnderTheNormalizedEmail() {
        // 1.Arrange
        final StoredWindowDao dao = new StoredWindowDao(List.of());
        final OtpAttemptLimiter limiter = persistentLimiter(dao);

        // 2.Act
        limiter.registerAttempt("  User@Example.com ");

        // 3.Assert
        Assertions.assertEquals(1, dao.window.getFailures());
        Assertions.assertEquals(EMAIL, dao.window.getEmailKey());
    }

    @Test
    void testRegisterAttemptRejectsTheNinthOnTheStoredWindow() {
        // 1.Arrange
        final OtpAttemptLimiter limiter = persistentLimiter(new StoredWindowDao(List.of()));
        for (int i = 0; i < 8; i++) {
            limiter.registerAttempt(EMAIL);
        }

        // 2.Act / 3.Assert
        Assertions.assertThrows(OtpAttemptsExceededException.class, () -> limiter.registerAttempt(EMAIL));
    }

    @ParameterizedTest
    @MethodSource("concurrentChanges")
    void testRegisterAttemptCountsOnceWhenTheWindowChangedConcurrently(final List<DataAccessException> conflicts) {
        // 1.Arrange
        final StoredWindowDao dao = new StoredWindowDao(conflicts);
        final OtpAttemptLimiter limiter = persistentLimiter(dao);

        // 2.Act
        limiter.registerAttempt(EMAIL);

        // 3.Assert
        Assertions.assertEquals(1, dao.window.getFailures());
    }

    @Test
    void testRegisterAttemptThrowsWhenTheThirdTryConflictsToo() {
        // 1.Arrange
        final OtpAttemptLimiter limiter = persistentLimiter(new StoredWindowDao(List.of(
                new DataIntegrityViolationException("first try"),
                new DataIntegrityViolationException("second try"),
                new DataIntegrityViolationException("third try"))));

        // 2.Act / 3.Assert
        Assertions.assertThrows(DataIntegrityViolationException.class, () -> limiter.registerAttempt(EMAIL));
    }

    @Test
    void testRegisterAttemptSaysHowLongTheWindowStillLasts() {
        // 1.Arrange — the window opened 10 of its 15 minutes ago
        final StoredWindowDao dao = new StoredWindowDao(List.of());
        final OtpAttemptLimiter limiter = persistentLimiter(dao);
        dao.window = OtpAttemptWindow.openedAt(EMAIL, NOW.minus(Duration.ofMinutes(10)));
        for (int i = 1; i < 8; i++) {
            limiter.registerAttempt(EMAIL);
        }

        // 2.Act
        final OtpAttemptsExceededException ex = Assertions.assertThrows(
                OtpAttemptsExceededException.class, () -> limiter.registerAttempt(EMAIL));

        // 3.Assert
        Assertions.assertEquals(300, ex.getRetryAfterSeconds());
    }

    @ParameterizedTest
    @CsvSource({"PT0S, 1", "PT-3S, 1", "PT0.001S, 1", "PT2S, 2", "PT2.000000001S, 3"})
    void testTheWaitIsWholeSecondsRoundedUpAndNeverZero(final Duration untilWindowEnds, final long expected) {
        // 1.Arrange / 2.Act
        final OtpAttemptsExceededException ex = new OtpAttemptsExceededException(untilWindowEnds);

        // 3.Assert
        Assertions.assertEquals(expected, ex.getRetryAfterSeconds());
    }

    @Test
    void testRegisterResetRequestRejectsTheSixthOfTheHour() {
        // 1.Arrange
        final StoredWindowDao dao = new StoredWindowDao(List.of());
        final OtpAttemptLimiter limiter = persistentLimiter(dao);
        dao.window = OtpAttemptWindow.openedAt("reset:" + EMAIL, NOW.minus(Duration.ofMinutes(50)));
        for (int i = 1; i < 5; i++) {
            limiter.registerResetRequest(EMAIL);
        }

        // 2.Act / 3.Assert
        Assertions.assertThrows(OtpAttemptsExceededException.class, () -> limiter.registerResetRequest(EMAIL));
    }

    @Test
    void testRegisterResetRequestCountsApartFromTheAttempts() {
        // 1.Arrange
        final OtpAttemptLimiter limiter = InMemoryOtpAttempts.limiter(1, Duration.ofMinutes(15));
        limiter.registerAttempt(EMAIL);
        limiter.registerAttempt(OtpAttemptLimiter.issuanceKey(EMAIL));

        // 2.Act / 3.Assert
        Assertions.assertDoesNotThrow(() -> limiter.registerResetRequest(EMAIL));
    }

    @Test
    void testRegisterLoginAttemptRejectsTheOnePastTheMaximum() {
        // 1.Arrange
        final OtpAttemptLimiter limiter = InMemoryOtpAttempts.limiter(2, Duration.ofMinutes(15));
        limiter.registerLoginAttempt(EMAIL);
        limiter.registerLoginAttempt(EMAIL);

        // 2.Act / 3.Assert
        Assertions.assertThrows(OtpAttemptsExceededException.class, () -> limiter.registerLoginAttempt(EMAIL));
    }

    @Test
    void testRegisterLoginAttemptCountsApartFromTheCodes() {
        // 1.Arrange
        final OtpAttemptLimiter limiter = InMemoryOtpAttempts.limiter(1, Duration.ofMinutes(15));
        limiter.registerLoginAttempt(EMAIL);

        // 2.Act / 3.Assert
        Assertions.assertDoesNotThrow(() -> limiter.registerAttempt(EMAIL));
    }

    private static List<List<DataAccessException>> concurrentChanges() {
        final DataAccessException insertedByAnother =
                new DataIntegrityViolationException("another first attempt won the insert");
        return List.of(List.of(insertedByAnother), List.of(insertedByAnother, insertedByAnother));
    }

    private static OtpAttemptLimiter persistentLimiter(final OtpAttemptWindowDao dao) {
        return new OtpAttemptLimiter(
                new StandardEnvironment(), dao, new OtpFailureRecorder(dao), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /** Holds one window and throws the given conflicts, in order, before it stores anything. */
    private static final class StoredWindowDao implements OtpAttemptWindowDao {

        private final Deque<DataAccessException> conflicts;
        private OtpAttemptWindow window;

        private StoredWindowDao(final List<DataAccessException> conflicts) {
            this.conflicts = new ArrayDeque<>(conflicts);
        }

        @Override
        public Optional<OtpAttemptWindow> findByEmailKey(final String emailKey) {
            return Optional.ofNullable(window);
        }

        @Override
        public void deleteByEmailKey(final String emailKey) {
            window = null;
        }

        @Override
        public OtpAttemptWindow registerFailure(
                final String emailKey, final Instant now, final Duration lockoutWindow) {
            if (!conflicts.isEmpty()) {
                throw conflicts.pop();
            }
            if (window == null) {
                window = OtpAttemptWindow.openedAt(emailKey, now);
            } else {
                window.registerFailure(now, lockoutWindow);
            }
            return window;
        }

        @Override
        public int deleteStartedBefore(final Instant cutoff) {
            return 0;
        }
    }
}
