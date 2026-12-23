package ar.edu.itba.paw.services.user;

/**
 * Deletes an account: the user row stays, anonymized, because other people's reservations, reviews,
 * messages and cars still point to it. Everything that belongs only to the account goes away.
 */
public interface UserAccountDeletionService {

    /**
     * In one transaction: deactivates the account's cars, removes its favorites, profile picture, documents
     * and one-time codes, and anonymizes the row ({@link UserService#markDeleted}). Deleting an account that
     * is already deleted does nothing.
     *
     * When {@code targetUserId} differs from {@code actingUserId} (an admin deleting another account), the
     * caller cannot delete the admin who promoted them.
     *
     * @throws ar.edu.itba.paw.exception.user.UserNotFoundException when {@code targetUserId} or
     *         {@code actingUserId} does not exist
     * @throws ar.edu.itba.paw.exception.admin.AdminCannotBlockGrantorException when an admin tries to delete
     *         the admin who promoted them
     * @throws ar.edu.itba.paw.exception.user.UserDeletionConflictException when the account takes part,
     *         as rider or as owner, in a running reservation or in a cancelled one with a refund receipt
     *         still missing; nothing changes
     * @throws ar.edu.itba.paw.exception.user.LastAdminDeletionException when the account is the only admin
     *         left; nothing changes
     */
    void deleteAccount(long targetUserId, long actingUserId);
}
