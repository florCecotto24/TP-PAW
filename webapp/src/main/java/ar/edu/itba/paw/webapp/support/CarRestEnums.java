package ar.edu.itba.paw.webapp.support;

import java.util.List;
import java.util.Locale;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.car.PriceMarketPosition;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.webapp.exception.UnknownEnumValueException;

/** Parses REST enum tokens ({@code openapi.yaml}) into domain enums; an unknown token is a 400. */
public final class CarRestEnums {

    private CarRestEnums() {
    }

    public static String toRestName(final Enum<?> value) {
        return value == null ? null : value.name().toLowerCase(Locale.ROOT);
    }

    public static Car.Type parseType(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return valueOf(Car.Type.class, raw.trim().toUpperCase(Locale.ROOT));
    }

    public static Car.Powertrain parsePowertrain(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return valueOf(Car.Powertrain.class, raw.trim().toUpperCase(Locale.ROOT));
    }

    public static Car.Transmission parseTransmission(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        final String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if ("SEMI_AUTOMATIC".equals(normalized)) {
            return Car.Transmission.SEMI_AUTOMATIC;
        }
        return valueOf(Car.Transmission.class, normalized);
    }

    /** Whether the {@code status} filter asks for every status: {@code all} and nothing else but blank values. */
    public static boolean isEveryStatus(final List<String> raw) {
        final List<String> present = raw.stream().filter(token -> token != null && !token.isBlank()).toList();
        return present.size() == 1 && "all".equalsIgnoreCase(present.get(0).trim());
    }

    public static Car.Status parseStatus(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return valueOf(Car.Status.class, raw.trim().toUpperCase(Locale.ROOT));
    }

    public static PriceMarketPosition parsePriceMarketPosition(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return valueOf(PriceMarketPosition.class, raw.trim().toUpperCase(Locale.ROOT));
    }

    public static MinimumRating parseMinimumRating(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return MinimumRating.fromStars(raw)
                .orElseThrow(() -> UnknownEnumValueException.of(MinimumRating.class));
    }

    private static <E extends Enum<E>> E valueOf(final Class<E> type, final String name) {
        try {
            return Enum.valueOf(type, name);
        } catch (final IllegalArgumentException ex) {
            throw UnknownEnumValueException.of(type);
        }
    }
}
