package ar.edu.itba.paw.webapp.support;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

import javax.ws.rs.BadRequestException;

import ar.edu.itba.paw.exception.MessageKeys;

/**
 * Parses canonical URNs from hypermedia links ({@code /cars/5}, {@code /cars/5/availabilities/9}, …).
 */
public final class RestUriPaths {

    public record CarAvailabilityIds(long carId, long availabilityId) {
    }

    public record BrandModelIds(long brandId, long modelId) {
    }

    private RestUriPaths() {
    }

    public static long parseCarId(final String carUri) {
        return parseIdAfterSegment(normalizePath(carUri), "cars");
    }

    public static long parseReservationId(final String reservationUri) {
        return parseIdAfterSegment(normalizePath(reservationUri), "reservations");
    }

    public static long parseUserId(final String userUri) {
        return parseIdAfterSegment(normalizePath(userUri), "users");
    }

    /**
     * The id in an optional filter that names a resource by URN ({@code ?owner=/users/5}): the id after the
     * {@code collection} segment, or {@code null} when the filter is absent. A URN of another collection, or of a
     * resource nested under one of its items ({@code /users/5/favorites/9}), is a {@code 400}.
     */
    public static Long optionalId(final String uri, final String collection) {
        if (uri == null || uri.isBlank()) {
            return null;
        }
        return parseIdAfterSegment(normalizePath(uri), collection);
    }

    /**
     * The message id in an optional {@code ?after=} filter of {@code reservationId}'s chat, or {@code null} when
     * absent. A URN that is not a message of that reservation is a {@code 400}.
     */
    public static Long optionalMessageId(final String uri, final long reservationId) {
        if (uri == null || uri.isBlank()) {
            return null;
        }
        final long[] ids = nestedIds(segments(normalizePath(uri)), "reservations", "messages");
        if (ids[0] != reservationId) {
            throw invalidUri();
        }
        return ids[1];
    }

    public static CarAvailabilityIds parseAvailabilityUri(final String availabilityUri) {
        final long[] ids = nestedIds(segments(normalizePath(availabilityUri)), "cars", "availabilities");
        return new CarAvailabilityIds(ids[0], ids[1]);
    }

    public static BrandModelIds parseModelUri(final String modelUri) {
        final long[] ids = nestedIds(segments(normalizePath(modelUri)), "brands", "models");
        return new BrandModelIds(ids[0], ids[1]);
    }

    /** The id of a URN that ends in {@code segment/{id}}. */
    private static long parseIdAfterSegment(final String path, final String segment) {
        final List<String> segments = segments(path);
        final int size = segments.size();
        if (size < 2 || !segment.equals(segments.get(size - 2))) {
            throw invalidUri();
        }
        return parsePositiveLong(segments.get(size - 1));
    }

    /** The parent and child ids of a URN that ends in {@code parent/{id}/child/{id}}. */
    private static long[] nestedIds(final List<String> segments, final String parent, final String child) {
        final int size = segments.size();
        if (size < 4 || !parent.equals(segments.get(size - 4)) || !child.equals(segments.get(size - 2))) {
            throw invalidUri();
        }
        return new long[] {parsePositiveLong(segments.get(size - 3)), parsePositiveLong(segments.get(size - 1))};
    }

    private static String normalizePath(final String uri) {
        if (uri == null || uri.isBlank()) {
            throw invalidUri();
        }
        String path = uri.trim();
        if (path.contains("://")) {
            path = absoluteUriPath(path);
        }
        final int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        return path;
    }

    private static String absoluteUriPath(final String uri) {
        final String path;
        try {
            path = URI.create(uri).getPath();
        } catch (final IllegalArgumentException ex) {
            throw new BadRequestException(MessageKeys.ERROR_INVALID_URI, ex);
        }
        if (path == null) {
            throw invalidUri();
        }
        return path;
    }

    private static List<String> segments(final String path) {
        return Arrays.stream(path.split("/"))
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static long parsePositiveLong(final String raw) {
        try {
            final long value = Long.parseLong(raw);
            if (value <= 0) {
                throw new NumberFormatException("non-positive");
            }
            return value;
        } catch (final NumberFormatException ex) {
            throw invalidUri();
        }
    }

    private static BadRequestException invalidUri() {
        return new BadRequestException(MessageKeys.ERROR_INVALID_URI);
    }
}
