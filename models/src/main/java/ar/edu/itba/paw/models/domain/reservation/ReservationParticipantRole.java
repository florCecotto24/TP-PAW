package ar.edu.itba.paw.models.domain.reservation;

import java.util.Locale;

/**
 * The hat a signed-in user wears for a given reservation: the person who booked the car, or the
 * car's owner. Used to route role-scoped reservation operations (self-cancellation, reviews)
 * without resorting to {@code "rider"}/{@code "owner"} string literals at call sites.
 */
public enum ReservationParticipantRole {
    RIDER,
    OWNER;

    /** Lower-case name used in query params ({@code rider}, {@code owner}). */
    public String paramValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Parses a role query param (case-insensitive). Jersey calls it to convert the param; an unknown value
     * throws {@link IllegalArgumentException}, which Jersey reports as an invalid parameter (400).
     */
    public static ReservationParticipantRole fromString(final String value) {
        for (final ReservationParticipantRole role : values()) {
            if (role.paramValue().equalsIgnoreCase(value == null ? "" : value.trim())) {
                return role;
            }
        }
        throw new IllegalArgumentException("Unknown participant role: " + value);
    }
}
