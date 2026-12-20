package ar.edu.itba.paw.persistence.config;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * The DAOs' clock in tests: the system time in UTC, unless a test fixes it with {@link #fixAt(Instant)}. The
 * context is shared, so a test that fixes it calls {@link #useSystemTime()} when it ends.
 */
public final class TestClock extends Clock {

    private volatile Instant fixed;

    public void fixAt(final Instant instant) {
        this.fixed = instant;
    }

    public void useSystemTime() {
        this.fixed = null;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(final ZoneId zone) {
        return Clock.fixed(instant(), zone);
    }

    @Override
    public Instant instant() {
        final Instant current = fixed;
        return current != null ? current : Instant.now();
    }
}
