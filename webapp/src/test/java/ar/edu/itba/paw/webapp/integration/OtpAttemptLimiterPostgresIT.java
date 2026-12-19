package ar.edu.itba.paw.webapp.integration;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.DockerClientFactory;

import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.services.user.OtpAttemptLimiter;
import ar.edu.itba.paw.services.user.OtpFailureRecorder;

/**
 * Not {@code @Transactional}: each thread commits its own attempt. Named {@code *IT} so Surefire skips it.
 * Run it with:
 * <pre>mvn test -pl webapp -am -Dtest=OtpAttemptLimiterPostgresIT -Dsurefire.failIfNoSpecifiedTests=false</pre>
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = OtpAttemptLimiterPostgresIT.LimiterConfig.class)
@EnabledIf("dockerAvailable")
class OtpAttemptLimiterPostgresIT {

    private static final String EMAIL = "otp-race@test.com";
    private static final String RESET_KEY = OtpAttemptLimiter.resetRequestKey(EMAIL);
    private static final int ATTEMPTS = 40;
    private static final int MAX_ATTEMPTS = 8;

    @Configuration
    @Import({PostgresCarSearchTestConfig.class, OtpFailureRecorder.class, OtpAttemptLimiter.class})
    static class LimiterConfig {
    }

    @Autowired
    private OtpAttemptLimiter limiter;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    static boolean dockerAvailable() {
        return DockerClientFactory.instance().isDockerAvailable();
    }

    @AfterEach
    void deleteWindow() {
        jdbcTemplate.update("DELETE FROM otp_attempt_windows WHERE email_key IN (?, ?)", EMAIL, RESET_KEY);
    }

    @Test
    void testSimultaneousAttemptsAreAllCountedAndOnlyTheAllowedOnesPass() throws Exception {
        // 1.Arrange
        final CyclicBarrier start = new CyclicBarrier(ATTEMPTS);
        final Callable<Boolean> attempt = () -> {
            start.await();
            try {
                limiter.registerAttempt(EMAIL);
                return true;
            } catch (final OtpAttemptsExceededException ex) {
                return false;
            }
        };

        // 2.Act
        final long passed = runInParallel(attempt).stream().filter(Boolean::booleanValue).count();

        // 3.Assert
        Assertions.assertEquals(MAX_ATTEMPTS, passed);
        Assertions.assertEquals(ATTEMPTS, storedFailures(EMAIL));
    }

    @Test
    void testAResetRequestCommitsWhenItsWindowIsDeletedWhileItWaits() throws Exception {
        // 1.Arrange
        jdbcTemplate.update(
                "INSERT INTO otp_attempt_windows (email_key, failures, window_start) VALUES (?, 3, now())", RESET_KEY);
        final TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        final ExecutorService pool = Executors.newSingleThreadExecutor();

        try {
            // 2.Act
            final Future<?> request = transaction.execute(purge -> {
                jdbcTemplate.update("DELETE FROM otp_attempt_windows WHERE email_key = ?", RESET_KEY);
                final Future<?> waiting = pool.submit(
                        () -> transaction.executeWithoutResult(status -> limiter.registerResetRequest(EMAIL)));
                awaitATransactionWaitingForALock();
                return waiting;
            });

            // 3.Assert
            Assertions.assertDoesNotThrow(() -> request.get(30, TimeUnit.SECONDS));
            Assertions.assertEquals(1, storedFailures(RESET_KEY));
        } finally {
            pool.shutdownNow();
        }
    }

    private void awaitATransactionWaitingForALock() {
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (jdbcTemplate.queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class) == 0) {
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("The reset request never waited for the deleted window");
            }
            Thread.onSpinWait();
        }
    }

    private static List<Boolean> runInParallel(final Callable<Boolean> task)
            throws InterruptedException, ExecutionException {
        final ExecutorService pool = Executors.newFixedThreadPool(ATTEMPTS);
        try {
            final List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < ATTEMPTS; i++) {
                results.add(pool.submit(task));
            }
            final List<Boolean> outcomes = new ArrayList<>();
            for (final Future<Boolean> result : results) {
                outcomes.add(result.get());
            }
            return outcomes;
        } finally {
            pool.shutdownNow();
        }
    }

    private int storedFailures(final String key) {
        return jdbcTemplate.queryForObject(
                "SELECT failures FROM otp_attempt_windows WHERE email_key = ?", Integer.class, key);
    }
}
