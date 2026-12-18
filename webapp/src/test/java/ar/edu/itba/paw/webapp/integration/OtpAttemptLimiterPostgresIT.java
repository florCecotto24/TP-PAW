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

import ar.edu.itba.paw.services.user.OtpAttemptLimiter;
import ar.edu.itba.paw.services.user.OtpFailureRecorder;

/**
 * Not {@code @Transactional}: each thread commits its own failure. Named {@code *IT} so Surefire skips it.
 * Run it with:
 * <pre>mvn test -pl webapp -am -Dtest=OtpAttemptLimiterPostgresIT -Dsurefire.failIfNoSpecifiedTests=false</pre>
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = OtpAttemptLimiterPostgresIT.LimiterConfig.class)
@EnabledIf("dockerAvailable")
class OtpAttemptLimiterPostgresIT {

    private static final String EMAIL = "otp-race@test.com";
    private static final int THREADS = 8;
    private static final int FAILURES_PER_THREAD = 5;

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
    void testConcurrentFailuresFromTheFirstOneAreAllCounted() throws Exception {
        // 1.Arrange
        final CyclicBarrier start = new CyclicBarrier(THREADS);
        final Callable<Void> failures = () -> {
            start.await();
            for (int i = 0; i < FAILURES_PER_THREAD; i++) {
                limiter.recordFailure(EMAIL);
            }
            return null;
        };

        // 2.Act
        runInParallel(failures);

        // 3.Assert
        Assertions.assertEquals(THREADS * FAILURES_PER_THREAD, storedFailures());
    }

    private static void runInParallel(final Callable<Void> task) throws InterruptedException, ExecutionException {
        final ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            final List<Future<Void>> results = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                results.add(pool.submit(task));
            }
            for (final Future<Void> result : results) {
                result.get();
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private int storedFailures() {
        return jdbcTemplate.queryForObject(
                "SELECT failures FROM otp_attempt_windows WHERE email_key = ?", Integer.class, EMAIL);
    }
}
