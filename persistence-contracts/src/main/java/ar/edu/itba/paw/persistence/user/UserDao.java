package ar.edu.itba.paw.persistence.user;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.security.UserRole;

/** Users, roles, profile fields, and listing-owner resolution joins. */
public interface UserDao {
    /**
     * Persists a new user row with the role / verification flag / grantor decided by the caller.
     * The DAO does not pick defaults for these values: the service tier is the single source of
     * truth for "what kind of account is this?". Standard self-registration passes
     * {@link UserRole#USER}, {@code emailValidated=false} and {@code assignedByUserId=null};
     * admin-initiated account creation passes {@link UserRole#ADMIN}, {@code emailValidated=true}
     * and the granting admin's id.
     */
    User createUser(String email, String forename, String surname, String passwordHash,
                    UserRole role, boolean emailValidated, Long assignedByUserId);

    /** Convenience self-registration overload: USER role, unverified email, no grantor. */
    default User createUser(final String email, final String forename, final String surname, final String passwordHash) {
        return createUser(email, forename, surname, passwordHash, UserRole.USER, false, null);
    }

    /** Convenience self-registration overload with no password set yet. */
    default User createUser(final String email, final String forename, final String surname) {
        return createUser(email, forename, surname, null, UserRole.USER, false, null);
    }

    Optional<User> getUserById(final long id);

    /**
     * Loads the user and locks its row ({@code SELECT ... FOR UPDATE}) until the transaction ends, re-reading
     * it from the database: with open-entity-manager-in-view the entity may already be in memory with stale
     * values. Call it before reading a file id that is about to be replaced, so concurrent replacements run
     * one after the other and none of them leaves an orphaned file. Pending writes of the current transaction
     * are flushed first, so the re-read keeps them.
     */
    Optional<User> getUserByIdForUpdate(long id);

    /**
     * The user's current {@code blocked} flag, read from the database (a scalar query, so never the copy held
     * by the persistence context). {@code false} when the user does not exist.
     */
    boolean isBlocked(long id);

    /** The user's current credentials epoch, read like {@link #isBlocked}; empty when the user does not exist. */
    Optional<Integer> findPasswordVersion(long id);

    /** Batch lookup for mail/scheduler jobs: one {@code WHERE id IN} query for every requested id. */
    List<User> getUsersByIds(Collection<Long> ids);

    /** The live account with {@code email}; a deleted account is never found by email. */
    Optional<User> findByEmail(final String email);

    /** Same as {@link #findByEmail}: a deleted account cannot sign in. */
    Optional<User> findByEmailForAuthentication(final String email);

    void updateUserName(long userId, String forename, String surname);

    void updatePhoneNumber(long userId, String phoneNumber);

    void updateBirthDate(long userId, LocalDate birthDate);

    void updateAbout(long userId, String about);

    void updateProfilePictureId(long userId, Long profilePictureImageId);

    void updateLicenseDocument(long userId, long fileId, boolean validated);
    void clearLicenseDocument(long userId);

    void updateIdentityDocument(long userId, long fileId, boolean validated);
    void clearIdentityDocument(long userId);

    void updateEmailValidated(long userId, boolean validated);

    /** Replaces the password hash and bumps {@code password_version} (credentials epoch). */
    void updatePasswordHash(long userId, String passwordHash);

    void updateLatestLocale(long userId, String localeTag);

    /** Persists the user's average rating as rider; {@code null} clears the value. The caller locked the user. */
    void updateRatingAsRider(long userId, java.math.BigDecimal average);

    /** Persists the user's average rating as owner; {@code null} clears the value. The caller locked the user. */
    void updateRatingAsOwner(long userId, java.math.BigDecimal average);

    /**
     * Roles assigned to {@code userId}, decoded as the typed enum so callers don't have to
     * re-parse strings at the auth tier. Read like {@link #isBlocked}: a role changed after the user was
     * loaded is seen.
     */
    List<UserRole> findRolesForUser(long userId);

    /** How many accounts that were not deleted have the admin role. */
    long countAdmins();

    /**
     * Sets {@code userId}'s role and records {@code assignedByUserId} as the granting admin. The
     * service tier decides which role to assign; the DAO just persists.
     */
    void updateUserRoleAndGrantor(long userId, UserRole role, Long assignedByUserId);

    /** Blocks {@code userId} for {@code reason}, replacing any previous reason. No-op for an unknown id. */
    void blockUser(long userId, UserBlockReason reason);

    /** Lifts {@code userId}'s block and clears its reason. No-op for an unknown id. */
    void unblockUser(long userId);

    /**
     * Lifts {@code userId}'s block only if it is blocked for {@code reason}; a block for any other reason
     * is left as is. Returns whether it unblocked.
     */
    boolean unblockUserIfBlockedFor(long userId, UserBlockReason reason);

    Page<User> findAllUsersPaginated(int page, int pageSize);

    /**
     * Admin user listing with optional filters. {@code role} and {@code query} may be {@code null}
     * to skip that filter; {@code blocked} is tri-state ({@code null} = any). Deleted accounts are never listed.
     */
    Page<User> findUsersPaginated(int page, int pageSize, Boolean blocked, UserRole role, String query);

    void updateIdentityValidated(long userId, boolean validated);

    void updateLicenseValidated(long userId, boolean validated);

    void updateCbu(final long userId, final String cbu);

    /**
     * Marks {@code userId} as deleted at {@code deletedAt} and anonymizes its row (see {@link User#anonymize}),
     * storing {@code unusableHash} as its password hash. The row is never removed: other people's
     * reservations, reviews and messages still point to it. No-op for an unknown id.
     */
    void markDeleted(long userId, OffsetDateTime deletedAt, String unusableHash);
}
