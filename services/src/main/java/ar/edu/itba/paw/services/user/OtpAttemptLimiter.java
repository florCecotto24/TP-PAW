package ar.edu.itba.paw.services.user;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;
import ar.edu.itba.paw.persistence.user.OtpAttemptWindowDao;

/**
 * Failed-attempt window for numeric OTPs (email verify / password reset).
 * Persisted in {@code otp_attempt_windows} so restart / multi-node share the same quota.
 * Unit tests may use {@link #forTests} (in-memory only).
 */
@Component
public class OtpAttemptLimiter {

    private static final Logger LOGGER = LoggerFactory.getLogger(OtpAttemptLimiter.class);

    private static final int DEFAULT_MAX_FAILED_ATTEMPTS = 8;
    private static final int DEFAULT_LOCKOUT_MINUTES = 15;

    private final int maxFailedAttempts;
    private final Duration lockoutWindow;
    private final OtpAttemptWindowDao otpAttemptWindowDao;
    private final OtpFailureRecorder otpFailureRecorder;
    /** Non-null only for {@link #forTests} — keeps unit tests free of a persistence layer. */
    private final ConcurrentMap<String, OtpAttemptWindow> inMemoryWindows;

    @Autowired
    public OtpAttemptLimiter(
            final Environment environment,
            final OtpAttemptWindowDao otpAttemptWindowDao,
            final OtpFailureRecorder otpFailureRecorder) {
        this(
                environment.getProperty(
                        "app.validation.otp-max-failed-attempts", Integer.class, DEFAULT_MAX_FAILED_ATTEMPTS),
                Duration.ofMinutes(Math.max(
                        1,
                        environment.getProperty(
                                "app.validation.otp-lockout-minutes", Integer.class, DEFAULT_LOCKOUT_MINUTES))),
                otpAttemptWindowDao,
                otpFailureRecorder,
                null);
    }

    /**
     * Test-only factory (same package). Keeps a single public constructor for Spring DI
     * (Effective Java: prefer static factories over constructor overloading).
     */
    static OtpAttemptLimiter forTests(final int maxFailedAttempts, final Duration lockoutWindow) {
        return new OtpAttemptLimiter(maxFailedAttempts, lockoutWindow, null, null, new ConcurrentHashMap<>());
    }

    private OtpAttemptLimiter(
            final int maxFailedAttempts,
            final Duration lockoutWindow,
            final OtpAttemptWindowDao otpAttemptWindowDao,
            final OtpFailureRecorder otpFailureRecorder,
            final ConcurrentMap<String, OtpAttemptWindow> inMemoryWindows) {
        this.maxFailedAttempts = Math.max(1, maxFailedAttempts);
        this.lockoutWindow = lockoutWindow == null || lockoutWindow.isNegative() || lockoutWindow.isZero()
                ? Duration.ofMinutes(DEFAULT_LOCKOUT_MINUTES)
                : lockoutWindow;
        this.otpAttemptWindowDao = otpAttemptWindowDao;
        this.otpFailureRecorder = otpFailureRecorder;
        this.inMemoryWindows = inMemoryWindows;
    }

    @Transactional(readOnly = true)
    public void assertAllowed(final String emailKey) {
        final String key = normalize(emailKey);
        final Instant now = Instant.now();
        final OtpAttemptWindow window = inMemoryWindows != null
                ? inMemoryWindows.get(key)
                : otpAttemptWindowDao.findByEmailKey(key).orElse(null);
        if (window == null || window.isExpired(now, lockoutWindow)) {
            return;
        }
        if (window.getFailures() >= maxFailedAttempts) {
            throw new OtpAttemptsExceededException();
        }
    }

    /** NOT_SUPPORTED suspends the caller's transaction, so an exception here never marks it rollback-only. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void recordFailure(final String emailKey) {
        final String key = normalize(emailKey);
        final Instant now = Instant.now();
        if (inMemoryWindows != null) {
            inMemoryWindows.compute(key, (ignored, existing) -> {
                if (existing == null) {
                    return OtpAttemptWindow.openedAt(key, now);
                }
                existing.registerFailure(now, lockoutWindow);
                return existing;
            });
            return;
        }
        try {
            otpFailureRecorder.record(key, now, lockoutWindow);
        } catch (final DataIntegrityViolationException | DataRetrievalFailureException e) {
            LOGGER.atDebug().log("OTP attempt window changed concurrently; retrying once");
            otpFailureRecorder.record(key, now, lockoutWindow);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void clear(final String emailKey) {
        final String key = normalize(emailKey);
        if (inMemoryWindows != null) {
            inMemoryWindows.remove(key);
            return;
        }
        otpAttemptWindowDao.deleteByEmailKey(key);
    }

    private static String normalize(final String emailKey) {
        return emailKey == null ? "" : emailKey.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /** Key space for email-verification OTP <em>issuance</em> (separate from failed-verify lockout). */
    public static String issuanceKey(final String email) {
        return "issue:" + normalize(email);
    }
}
