package ar.edu.itba.paw.services.support;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.user.PasswordResetCode;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.persistence.user.PasswordResetCodeDao;

/**
 * State-based in-memory fake for {@link PasswordResetCodeDao}: the single
 * row per user ({@code UNIQUE (user_id)}, so a second {@code insert} fails) lives in a map, writes mutate it and the read-side contract
 * ({@code hasActiveCode}, {@code findActiveCode}, {@code deleteIfValid}) answers from it. Tests
 * observe the SUT through this persisted state — {@link #storedCodeFor(long)} reads the row (the
 * digest the service stores) a write left behind — never through recorded interactions.
 */
public class InMemoryPasswordResetCodeDao implements PasswordResetCodeDao {

    private final Map<Long, PasswordResetCode> rowsByUserId = new HashMap<>();

    /** Seeds a persisted row, as if a previous issuance had stored it. */
    public void seedCode(final long userId, final String salt, final String code, final Instant expiresAt) {
        rowsByUserId.put(userId, new PasswordResetCode(
                userOf(userId), salt, code, expiresAt, expiresAt.minus(Duration.ofMinutes(5))));
    }

    public Optional<PasswordResetCode> storedRowFor(final long userId) {
        return Optional.ofNullable(rowsByUserId.get(userId));
    }

    /** The code currently persisted for the user (regardless of expiry); empty when none stored. */
    public Optional<String> storedCodeFor(final long userId) {
        return Optional.ofNullable(rowsByUserId.get(userId)).map(PasswordResetCode::getCode);
    }

    @Override
    public void deleteForUser(final long userId) {
        rowsByUserId.remove(userId);
    }

    @Override
    public void insert(
            final long userId,
            final String salt,
            final String code,
            final Instant expiresAt,
            final Instant createdAt) {
        if (rowsByUserId.containsKey(userId)) {
            throw new IllegalStateException("password_reset_codes_user_id_unique violated for user " + userId);
        }
        rowsByUserId.put(userId, new PasswordResetCode(userOf(userId), salt, code, expiresAt, createdAt));
    }

    @Override
    public boolean deleteIfValid(final long userId, final String code, final Instant now) {
        final PasswordResetCode row = rowsByUserId.get(userId);
        if (row == null || !row.getCode().equals(code) || !row.getExpiresAt().isAfter(now)) {
            return false;
        }
        rowsByUserId.remove(userId);
        return true;
    }

    @Override
    public Optional<PasswordResetCode> findActiveCode(final long userId, final Instant now) {
        return Optional.ofNullable(rowsByUserId.get(userId)).filter(row -> row.getExpiresAt().isAfter(now));
    }

    @Override
    public boolean hasActiveCode(final long userId, final Instant now) {
        final PasswordResetCode row = rowsByUserId.get(userId);
        return row != null && row.getExpiresAt().isAfter(now);
    }

    @Override
    public int deleteExpired(final Instant now) {
        final int before = rowsByUserId.size();
        rowsByUserId.values().removeIf(row -> row.getExpiresAt().isBefore(now));
        return before - rowsByUserId.size();
    }

    private static User userOf(final long userId) {
        return User.identities(userId, "user@test.com", "Test", "User");
    }
}
