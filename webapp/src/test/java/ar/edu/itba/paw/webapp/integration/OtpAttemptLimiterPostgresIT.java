package ar.edu.itba.paw.webapp.integration;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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

    static boolean dockerAvailable() {
        return DockerClientFactory.instance().isDockerAvailable();
    }

    @AfterEach
    void deleteWindow() {
        jdbcTemplate.update("DELETE FROM otp_attempt_windows WHERE email_key = ?", EMAIL);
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
        Assertions.assertEquals(ATTEMPTS, storedFailures());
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

    private int storedFailures() {
        return jdbcTemplate.queryForObject(
                "SELECT failures FROM otp_attempt_windows WHERE email_key = ?", Integer.class, EMAIL);
    }
}
