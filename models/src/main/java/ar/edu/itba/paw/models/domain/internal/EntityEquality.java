package ar.edu.itba.paw.models.domain.internal;

import java.util.Objects;

/**
 * Helpers that consolidate the JPA-friendly {@code equals}/{@code hashCode} contract used by the
 * domain entities.
 *
 * Equality: two entities of the same mapped class ({@code instanceof}, which Hibernate proxies pass because they
 * extend it) are equal iff both have a persisted primary key and that key matches. Transient instances
 * ({@code id == 0}, or a {@code null} embedded id) are only equal to themselves ({@code ==}). Callers pass ids
 * read through getters, which a proxy answers without loading the row.
 *
 * Hash code: the hash of the id, so equal entities share it. A transient instance changes its hash when it gets
 * its generated key; no entity is kept in a hashed collection before it is persisted.
 */
public final class EntityEquality {

    private EntityEquality() {
    }

    /** Equality predicate for entities keyed by a {@code long} primary key. */
    public static boolean equalsByLongId(final long selfId, final long otherId) {
        if (selfId == 0L || otherId == 0L) {
            return false;
        }
        return selfId == otherId;
    }

    /** Hash of a {@code long}-keyed entity. */
    public static int hashByLongId(final long id) {
        return Long.hashCode(id);
    }

    /**
     * Equality predicate for entities keyed by an embedded composite id object. {@code null} keys
     * (transient rows) are never equal to anything other than themselves; the caller is expected to
     * have already short-circuited the {@code self == other} case.
     */
    public static boolean equalsByEmbeddedId(final Object selfId, final Object otherId) {
        if (selfId == null || otherId == null) {
            return false;
        }
        return selfId.equals(otherId);
    }

    /** Hash of an entity keyed by an embedded composite id. */
    public static int hashByEmbeddedId(final Object id) {
        return Objects.hashCode(id);
    }
}
