package ar.edu.itba.paw.webapp.support;

import java.util.Locale;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.webapp.exception.UnknownEnumValueException;

/** Maps reservation lifecycle enums to REST snake_case names ({@code openapi.yaml}). */
public final class ReservationRestEnums {

    private ReservationRestEnums() {
    }

    public static String toRestName(final Reservation.Status status) {
        if (status == null) {
            return null;
        }
        return status.name().toLowerCase(Locale.ROOT);
    }

    /** Parses a non-blank status token; a blank or unknown one is a 400. */
    public static Reservation.Status parseStatus(final String raw) {
        if (raw == null || raw.isBlank()) {
            throw UnknownEnumValueException.of(Reservation.Status.class);
        }
        try {
            return Reservation.Status.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (final IllegalArgumentException ex) {
            throw UnknownEnumValueException.of(Reservation.Status.class);
        }
    }
}
