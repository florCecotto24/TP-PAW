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
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;
import ar.edu.itba.paw.persistence.user.OtpAttemptWindowDao;

/**
 * Attempt window for numeric OTPs (email verify / password reset): every attempt counts until a right code
 * clears the window.
 * Persisted in {@code otp_attempt_windows} so restart / multi-node share the same quota.
 * Unit tests may use {@link #forTests} (in-memory only).
 */
@Component
public class OtpAttemptLimiter {

    private static final Logger LOGGER = LoggerFactory.getLogger(OtpAttemptLimiter.class);

    private static final int DEFAULT_MAX_FAILED_ATTEMPTS = 8;
    private static final int DEFAULT_LOCKOUT_MINUTES = 15;
    private static final int MAX_RECORD_TRIES = 3;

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

    /**
     * Counts one attempt and rejects it when it is past the limit. Call it before looking at the code.
     *
     * <p>Deliberately NOT {@code @Transactional}: each try commits on its own, on the connection the request
     * already holds. Inside a caller's transaction the count is part of it, so a rollback discards it.
     *
     * @throws OtpAttemptsExceededException when the window already had the maximum number of attempts
     */
    public void registerAttempt(final String emailKey) {
        if (countAttempt(normalize(emailKey), Instant.now()) > maxFailedAttempts) {
            throw new OtpAttemptsExceededException();
        }
    }

    private int countAttempt(final String key, final Instant now) {
        if (inMemoryWindows != null) {
            return inMemoryWindows.compute(key, (ignored, existing) -> {
                if (existing == null) {
                    return OtpAttemptWindow.openedAt(key, now);
                }
                existing.registerFailure(now, lockoutWindow);
                return existing;
            }).getFailures();
        }
        for (int tries = 1; ; tries++) {
            try {
                return otpFailureRecorder.record(key, now, lockoutWindow);
            } catch (final DataIntegrityViolationException | DataRetrievalFailureException e) {
                if (tries == MAX_RECORD_TRIES) {
                    throw e;
                }
                LOGGER.atDebug().addArgument(tries)
                        .log("OTP attempt window changed concurrently on try {}; retrying");
            }
        }
    }

    /** Joins the caller's transaction: if using the code rolls back, the attempt stays counted. */
    @Transactional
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
