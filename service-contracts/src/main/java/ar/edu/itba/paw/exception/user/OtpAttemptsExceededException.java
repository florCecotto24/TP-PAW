package ar.edu.itba.paw.exception.user;

import java.time.Duration;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/** Raised when an account used up its OTP attempts, sign-in attempts or password-reset requests of the window. */
public final class OtpAttemptsExceededException extends RydenException {

    private final long retryAfterSeconds;

    /** @param untilWindowEnds how long until the window expires and attempts count from zero again */
    public OtpAttemptsExceededException(final Duration untilWindowEnds) {
        super(MessageKeys.USER_OTP_ATTEMPTS_EXCEEDED);
        this.retryAfterSeconds = Math.max(1, untilWindowEnds.plusSeconds(1).minusNanos(1).getSeconds());
    }

    /** Whole seconds until the window expires, rounded up and never below 1. */
    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
