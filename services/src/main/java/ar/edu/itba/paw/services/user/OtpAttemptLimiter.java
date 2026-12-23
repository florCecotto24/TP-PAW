package ar.edu.itba.paw.services.user;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;
import ar.edu.itba.paw.persistence.user.OtpAttemptWindowDao;

/**
 * Attempt window for numeric OTPs (email verify / password reset): every attempt counts until a right code
 * clears the window. Wrong passwords at sign-in and password-reset requests have windows of their own.
 * Persisted in {@code otp_attempt_windows} so restart / multi-node share the same quota.
 *
 * Counted per account, not per client address: the guess is against the secret of one account, and a limit per
 * address would start over with each new one.
 */
@Component
public class OtpAttemptLimiter {

    private static final Logger LOGGER = LoggerFactory.getLogger(OtpAttemptLimiter.class);

    private static final int DEFAULT_MAX_FAILED_ATTEMPTS = 8;
    private static final int DEFAULT_LOCKOUT_MINUTES = 15;
    private static final int DEFAULT_MAX_RESET_REQUESTS = 5;
    private static final int DEFAULT_RESET_REQUEST_WINDOW_MINUTES = 60;
    private static final int MAX_RECORD_TRIES = 3;

    private final int maxFailedAttempts;
    private final Duration lockoutWindow;
    private final int maxResetRequests;
    private final Duration resetRequestWindow;
    private final OtpAttemptWindowDao otpAttemptWindowDao;
    private final OtpFailureRecorder otpFailureRecorder;
    private final Clock clock;

    @Autowired
    public OtpAttemptLimiter(
            final Environment environment,
            final OtpAttemptWindowDao otpAttemptWindowDao,
            final OtpFailureRecorder otpFailureRecorder,
            final Clock clock) {
        this.maxFailedAttempts = Math.max(1, environment.getProperty(
                "app.validation.otp-max-failed-attempts", Integer.class, DEFAULT_MAX_FAILED_ATTEMPTS));
        this.lockoutWindow = minutes(environment.getProperty(
                "app.validation.otp-lockout-minutes", Integer.class, DEFAULT_LOCKOUT_MINUTES));
        this.maxResetRequests = Math.max(1, environment.getProperty(
                "app.validation.reset-request-max", Integer.class, DEFAULT_MAX_RESET_REQUESTS));
        this.resetRequestWindow = minutes(environment.getProperty(
                "app.validation.reset-request-window-minutes", Integer.class, DEFAULT_RESET_REQUEST_WINDOW_MINUTES));
        this.otpAttemptWindowDao = otpAttemptWindowDao;
        this.otpFailureRecorder = otpFailureRecorder;
        this.clock = clock;
    }

    private static Duration minutes(final int configured) {
        return Duration.ofMinutes(Math.max(1, configured));
    }

    /**
     * Counts one attempt and rejects it when it is past the limit. Call it before looking at the code.
     *
     * Deliberately NOT {@code @Transactional}: each try commits on its own before the code is checked, so a later
     * rollback does not discard it. Inside a caller's transaction the count is part of it, so a rollback discards it.
     *
     * @throws OtpAttemptsExceededException when the window already had the maximum number of attempts
     */
    public void registerAttempt(final String emailKey) {
        register(normalize(emailKey), maxFailedAttempts, lockoutWindow);
    }

    /**
     * Rejects a sign-in with a password while its window of wrong passwords is full, before the password is
     * compared: if the right one still got in, it would answer differently from the wrong ones during the lockout
     * and the limit would not slow down a guess at all. Counts nothing. The mailed reset code is not affected.
     *
     * @throws OtpAttemptsExceededException while the window has the maximum number of wrong passwords
     */
    @Transactional(readOnly = true)
    public void requireLoginAllowed(final String email) {
        final String key = loginKey(email);
        final Instant now = Instant.now(clock);
        final Optional<OtpAttemptWindow> window = otpAttemptWindowDao.findByEmailKey(key);
        window.filter(w -> !w.isExpired(now, lockoutWindow) && w.getFailures() >= maxFailedAttempts)
                .ifPresent(w -> {
                    throw new OtpAttemptsExceededException(Duration.between(now, w.expiresAt(lockoutWindow)));
                });
    }

    /**
     * Counts one wrong password at sign-in, with the same limit as the codes but in its own window.
     * Call it once the comparison failed and outside any transaction, as {@link #registerAttempt}.
     *
     * @throws OtpAttemptsExceededException when the window already had the maximum number of attempts
     */
    public void registerLoginAttempt(final String email) {
        register(loginKey(email), maxFailedAttempts, lockoutWindow);
    }

    /**
     * Counts one password-reset request of the account, in its own window, and rejects it past the quota.
     * Call it with the user row locked, as {@link #registerAttempt} inside a transaction.
     *
     * @throws OtpAttemptsExceededException when the window already had the maximum number of requests
     */
    public void registerResetRequest(final String email) {
        register(resetRequestKey(email), maxResetRequests, resetRequestWindow);
    }

    private void register(final String key, final int maximum, final Duration window) {
        final Instant now = Instant.now(clock);
        final OtpAttemptWindow counted = countAttempt(key, now, window);
        if (counted.getFailures() > maximum) {
            throw new OtpAttemptsExceededException(Duration.between(now, counted.expiresAt(window)));
        }
    }

    private OtpAttemptWindow countAttempt(final String key, final Instant now, final Duration window) {
        for (int tries = 1; ; tries++) {
            try {
                return otpFailureRecorder.record(key, now, window);
            } catch (final DataIntegrityViolationException e) {
                if (tries == MAX_RECORD_TRIES) {
                    throw e;
                }
                LOGGER.atDebug().addArgument(tries)
                        .log("OTP attempt window changed concurrently on try {}; retrying");
            }
        }
    }

    /**
     * Deletes the windows that expired before {@code now} in every key space. The cutoff is the longest window
     * there is, so a {@code reset:} window outlives the others; an expired row left a while longer is harmless
     * because {@link OtpAttemptWindow#registerFailure} overwrites it.
     */
    public int purgeExpiredWindows(final Instant now) {
        return otpAttemptWindowDao.deleteStartedBefore(OtpAttemptWindow.latestExpiredStart(now, longestWindow()));
    }

    private Duration longestWindow() {
        return lockoutWindow.compareTo(resetRequestWindow) >= 0 ? lockoutWindow : resetRequestWindow;
    }

    /** Joins the caller's transaction: if using the code rolls back, the attempt stays counted. */
    @Transactional
    public void clear(final String emailKey) {
        otpAttemptWindowDao.deleteByEmailKey(normalize(emailKey));
    }

    private static String normalize(final String emailKey) {
        return emailKey == null ? "" : emailKey.trim().toLowerCase(Locale.ROOT);
    }

    /** Key space for email-verification OTP <em>issuance</em> (separate from failed-verify lockout). */
    public static String issuanceKey(final String email) {
        return "issue:" + normalize(email);
    }

    /** Key space for wrong passwords at sign-in. */
    public static String loginKey(final String email) {
        return "login:" + normalize(email);
    }

    /** Key space for password-reset requests. */
    public static String resetRequestKey(final String email) {
        return "reset:" + normalize(email);
    }
}
