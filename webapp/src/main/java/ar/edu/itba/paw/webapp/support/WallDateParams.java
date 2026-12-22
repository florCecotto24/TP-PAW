package ar.edu.itba.paw.webapp.support;

import java.time.LocalDate;

/** Reads the optional {@code yyyy-MM-dd} query params that {@code @ValidIsoLocalDate} already validated. */
final class WallDateParams {

    private WallDateParams() {
    }

    /** The day, or {@code null} when the param is absent or blank. */
    static LocalDate parse(final String value) {
        return value == null || value.isBlank() ? null : LocalDate.parse(value.trim());
    }
}
