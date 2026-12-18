package ar.edu.itba.paw.services.user;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataRetrievalFailureException;

import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;
import ar.edu.itba.paw.persistence.user.OtpAttemptWindowDao;

class OtpAttemptLimiterTest {

    private static final String EMAIL = "user@example.com";

    @Test
    void testAllowsUntilMaxFailuresThenLocks() {
        // 1.Arrange
        final OtpAttemptLimiter limiter = OtpAttemptLimiter.forTests(3, Duration.ofMinutes(15));
        final String email = "user@example.com";

        // 2.Act
        limiter.recordFailure(email);
        limiter.recordFailure(email);
        limiter.assertAllowed(email);
        limiter.recordFailure(email);

        // 3.Assert
        Assertions.assertThrows(OtpAttemptsExceededException.class, () -> limiter.assertAllowed(email));
    }

    @Test
    void testClearResetsWindow() {
        // 1.Arrange
        final OtpAttemptLimiter limiter = OtpAttemptLimiter.forTests(2, Duration.ofMinutes(15));
        final String email = "user@example.com";
        limiter.recordFailure(email);
        limiter.recordFailure(email);

        // 2.Act
        limiter.clear(email);

        // 3.Assert
        Assertions.assertDoesNotThrow(() -> limiter.assertAllowed(email));
    }

    @Test
    void testRecordFailureStoresTheFailureUnderTheNormalizedEmail() {
        // 1.Arrange
        final StoredWindowDao dao = new StoredWindowDao(List.of());
        final OtpAttemptLimiter limiter = persistentLimiter(dao);

        // 2.Act
        limiter.recordFailure("  User@Example.com ");

        // 3.Assert
        Assertions.assertEquals(1, dao.window.getFailures());
        Assertions.assertEquals(EMAIL, dao.window.getEmailKey());
    }

    @ParameterizedTest
    @MethodSource("concurrentChanges")
    void testRecordFailureCountsTheFailureWhenTheWindowChangedConcurrently(final DataAccessException conflict) {
        // 1.Arrange
        final StoredWindowDao dao = new StoredWindowDao(List.of(conflict));
        final OtpAttemptLimiter limiter = persistentLimiter(dao);

        // 2.Act
        limiter.recordFailure(EMAIL);

        // 3.Assert
        Assertions.assertEquals(1, dao.window.getFailures());
    }

    @Test
    void testRecordFailureThrowsWhenTheRetryConflictsToo() {
        // 1.Arrange
        final OtpAttemptLimiter limiter = persistentLimiter(new StoredWindowDao(List.of(
                new DataIntegrityViolationException("first try"),
                new DataIntegrityViolationException("second try"))));

        // 2.Act / 3.Assert
        Assertions.assertThrows(DataIntegrityViolationException.class, () -> limiter.recordFailure(EMAIL));
    }

    private static List<DataAccessException> concurrentChanges() {
        return List.of(
                new DataIntegrityViolationException("another first failure won the insert"),
                new DataRetrievalFailureException("the window was cleared"));
    }

    private static OtpAttemptLimiter persistentLimiter(final OtpAttemptWindowDao dao) {
        return new OtpAttemptLimiter(new StandardEnvironment(), dao, new OtpFailureRecorder(dao));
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
    }
}
