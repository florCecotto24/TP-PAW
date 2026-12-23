package ar.edu.itba.paw.services.support;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.user.EmailVerificationCode;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.persistence.user.EmailVerificationCodeDao;

/**
 * State-based in-memory fake for {@link EmailVerificationCodeDao}: the
 * single active row per user lives in a map, writes mutate it and the read-side contract
 * ({@code hasActiveCode}, {@code findActiveCodes}, {@code deleteIfValid}) answers from it. Tests
 * observe the SUT through this persisted state — {@link #storedCodeFor(long)} reads the row (the
 * digest the service stores) a write left behind — never through recorded interactions.
 */
public class InMemoryEmailVerificationCodeDao implements EmailVerificationCodeDao {

    private final Map<Long, EmailVerificationCode> rowsByUserId = new HashMap<>();

    /** Seeds a persisted row, as if a previous issuance had stored it. */
    public void seedCode(final long userId, final String salt, final String code, final Instant expiresAt) {
        rowsByUserId.put(userId, new EmailVerificationCode(userOf(userId), salt, code, expiresAt, Instant.now()));
    }

    public Optional<EmailVerificationCode> storedRowFor(final long userId) {
        return Optional.ofNullable(rowsByUserId.get(userId));
    }

    /** The code currently persisted for the user (regardless of expiry); empty when none stored. */
    public Optional<String> storedCodeFor(final long userId) {
        return Optional.ofNullable(rowsByUserId.get(userId)).map(EmailVerificationCode::getCode);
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
        rowsByUserId.put(userId, new EmailVerificationCode(userOf(userId), salt, code, expiresAt, createdAt));
    }

    @Override
    public boolean deleteIfValid(final long userId, final String code, final Instant now) {
        final EmailVerificationCode row = rowsByUserId.get(userId);
        if (row == null || !row.getCode().equals(code) || !row.getExpiresAt().isAfter(now)) {
            return false;
        }
        rowsByUserId.remove(userId);
        return true;
    }

    @Override
    public List<EmailVerificationCode> findActiveCodes(final long userId, final Instant now) {
        return Optional.ofNullable(rowsByUserId.get(userId))
                .filter(row -> row.getExpiresAt().isAfter(now))
                .stream()
                .toList();
    }

    @Override
    public boolean hasActiveCode(final long userId, final Instant now) {
        final EmailVerificationCode row = rowsByUserId.get(userId);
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
