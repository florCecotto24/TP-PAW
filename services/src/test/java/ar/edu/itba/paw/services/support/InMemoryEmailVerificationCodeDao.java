package ar.edu.itba.paw.services.support;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import ar.edu.itba.paw.models.domain.user.EmailVerificationCode;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.persistence.user.EmailVerificationCodeDao;

/**
 * State-based in-memory fake for {@link EmailVerificationCodeDao}: the rows live in a list, and an
 * {@code insert} never replaces another one, because the table has no {@code UNIQUE (user_id)}. Tests
 * observe the SUT through this persisted state — {@link #storedCodeFor(long)} reads the row (the
 * digest the service stores) a write left behind — never through recorded interactions.
 */
public class InMemoryEmailVerificationCodeDao implements EmailVerificationCodeDao {

    private final List<EmailVerificationCode> rows = new ArrayList<>();

    /** Seeds a persisted row, as if a previous issuance had stored it. */
    public void seedCode(final long userId, final String salt, final String code, final Instant expiresAt) {
        insert(userId, salt, code, expiresAt, expiresAt.minus(Duration.ofMinutes(5)));
    }

    /** The row of the user, expired or not; fails when a new code left the previous one behind. */
    public Optional<EmailVerificationCode> storedRowFor(final long userId) {
        final List<EmailVerificationCode> stored = rowsOf(userId).toList();
        if (stored.size() > 1) {
            throw new IllegalStateException(stored.size() + " codes stored for user " + userId);
        }
        return stored.stream().findFirst();
    }

    /** The code currently persisted for the user (regardless of expiry); empty when none stored. */
    public Optional<String> storedCodeFor(final long userId) {
        return storedRowFor(userId).map(EmailVerificationCode::getCode);
    }

    @Override
    public void deleteForUser(final long userId) {
        rows.removeIf(row -> row.getUserId() == userId);
    }

    @Override
    public void insert(
            final long userId,
            final String salt,
            final String code,
            final Instant expiresAt,
            final Instant createdAt) {
        rows.add(new EmailVerificationCode(userOf(userId), salt, code, expiresAt, createdAt));
    }

    @Override
    public boolean deleteIfValid(final long userId, final String code, final Instant now) {
        return rows.removeIf(row ->
                row.getUserId() == userId && row.getCode().equals(code) && row.getExpiresAt().isAfter(now));
    }

    @Override
    public List<EmailVerificationCode> findActiveCodes(final long userId, final Instant now) {
        return rowsOf(userId).filter(row -> row.getExpiresAt().isAfter(now)).toList();
    }

    @Override
    public boolean hasActiveCode(final long userId, final Instant now) {
        return rowsOf(userId).anyMatch(row -> row.getExpiresAt().isAfter(now));
    }

    @Override
    public int deleteExpired(final Instant now) {
        final int before = rows.size();
        rows.removeIf(row -> row.getExpiresAt().isBefore(now));
        return before - rows.size();
    }

    private Stream<EmailVerificationCode> rowsOf(final long userId) {
        return rows.stream().filter(row -> row.getUserId() == userId);
    }

    private static User userOf(final long userId) {
        return User.identities(userId, "user@test.com", "Test", "User");
    }
}
