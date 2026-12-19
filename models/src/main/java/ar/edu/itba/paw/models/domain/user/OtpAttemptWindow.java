package ar.edu.itba.paw.models.domain.user;

import java.time.Duration;
import java.time.Instant;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;

/**
 * Attempt window of an account. The key is the normalized email for the OTP codes tried, and the email with a
 * prefix for the other counts: {@code login:} wrong passwords, {@code reset:} password-reset requests and
 * {@code issue:} verification codes issued.
 * Survives JVM restart; shared across nodes that use the same database.
 */
@Entity
@Table(name = "otp_attempt_windows")
public class OtpAttemptWindow {

    @Id
    @Column(name = "email_key", nullable = false, length = 255)
    private String emailKey;

    @Column(name = "failures", nullable = false)
    private int failures;

    @Column(name = "window_start", nullable = false)
    private Instant windowStart;

    /* package */ OtpAttemptWindow() {
    }

    private OtpAttemptWindow(final String emailKey, final int failures, final Instant windowStart) {
        this.emailKey = emailKey;
        this.failures = failures;
        this.windowStart = windowStart;
    }

    public static OtpAttemptWindow openedAt(final String emailKey, final Instant now) {
        return new OtpAttemptWindow(emailKey, 1, now);
    }

    public boolean isExpired(final Instant now, final Duration lockoutWindow) {
        return expiresAt(lockoutWindow).isBefore(now);
    }

    /** A window opened before this instant has expired at {@code now}: the bulk form of {@link #isExpired}. */
    public static Instant latestExpiredStart(final Instant now, final Duration lockoutWindow) {
        return now.minus(lockoutWindow);
    }

    public Instant expiresAt(final Duration lockoutWindow) {
        return windowStart.plus(lockoutWindow);
    }

    public void registerFailure(final Instant now, final Duration lockoutWindow) {
        if (isExpired(now, lockoutWindow)) {
            failures = 1;
            windowStart = now;
            return;
        }
        failures++;
    }

    public String getEmailKey() {
        return emailKey;
    }

    public int getFailures() {
        return failures;
    }

    public Instant getWindowStart() {
        return windowStart;
    }
}
