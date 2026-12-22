package ar.edu.itba.paw.services.user;


import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarWithCover;
import ar.edu.itba.paw.models.dto.reservation.ReservationCard;
import ar.edu.itba.paw.models.dto.reservation.ReservationMessageDto;
import ar.edu.itba.paw.models.util.search.ReservationSearchCriteria;

/** Admin operations: user management, car moderation, catalog validation, and reservation inspection. */
public interface AdminService {

    void promoteUserToAdmin(long targetUserId, long assignedByUserId);

    void demoteUserFromAdmin(long targetUserId, long assignedByUserId);

    /**
     * Provisions a pre-verified admin. A random unusable password hash is stored; the invitee
     * sets their password via the existing password-reset OTP email (never mailed in clear).
     *
     * @throws ar.edu.itba.paw.exception.admin.AdminPromoterNotAdminException when {@code assignedByUserId}
     *         is not an administrator in the database
     */
    User createAdminUser(String email, String forename, String surname,
                         long assignedByUserId, Locale locale);

    /**
     * @throws ar.edu.itba.paw.exception.user.UserDeletedException when the target account was deleted
     */
    void blockUser(long targetUserId, long actingAdminId);

    /**
     * @throws ar.edu.itba.paw.exception.user.UserDeletedException when the target account was deleted
     */
    void unblockUser(long targetUserId, long actingAdminId);

    /**
     * Deletes another user's account through {@link UserAccountDeletionService#deleteAccount}, after the same
     * grantor/self guards as {@link #blockUser}. Deleting an account that is already deleted does nothing.
     *
     * @throws ar.edu.itba.paw.exception.user.UserDeletionConflictException when the account has a running
     *         reservation or a pending refund
     */
    void deleteUser(long targetUserId, long actingAdminId);

    /**
     * Takes the car off the market, cancels its pending and accepted reservations and mails its owner. Does
     * nothing when an admin had already paused it.
     */
    void adminPauseCar(long carId, long actingAdminId);

    /**
     * Releases the admin pause of the car.
     *
     * @throws ar.edu.itba.paw.exception.admin.AdminCannotResumeOwnCarException when the admin owns the car
     */
    void adminResumeCar(long carId, long actingAdminId);

    /**
     * Validates a pending brand.
     *
     * @return the approved brand
     * @throws ar.edu.itba.paw.exception.car.CarBrandNotFoundException when the brand does not exist
     * @throws ar.edu.itba.paw.exception.admin.AdminPromoterNotAdminException when {@code actingAdminId} is not
     *         an admin
     */
    CarBrand validateCarBrand(long brandId, long actingAdminId);

    /**
     * Rejects a pending brand: removes it with its models. Its cars are left without a model, and the owner of each
     * one that is not deactivated gets a mail.
     *
     * @throws ar.edu.itba.paw.exception.car.CarBrandNotFoundException when the brand does not exist
     * @throws ar.edu.itba.paw.exception.car.CatalogEntryValidatedException when the brand is already approved
     * @throws ar.edu.itba.paw.exception.admin.AdminPromoterNotAdminException when {@code actingAdminId} is not
     *         an admin
     */
    void rejectCarBrand(long brandId, long actingAdminId);

    /**
     * Validates a pending catalog entry: validates the model and, if its brand is also pending, validates the brand.
     * Notifies by email each affected car owner (in each owner's mail locale) indicating whether only the model or
     * both brand and model were validated. A model already approved is returned as it is, and nobody is mailed.
     *
     * @return the approved model
     * @throws ar.edu.itba.paw.exception.car.CarModelNotFoundException when the model does not exist
     * @throws ar.edu.itba.paw.exception.admin.AdminPromoterNotAdminException when {@code actingAdminId} is not
     *         an admin
     */
    CarModel validateCatalogEntry(long modelId, long actingAdminId);

    /**
     * Rejects a pending catalog entry: removes the model and, if its brand is pending and has no remaining models,
     * removes the brand too. Notifies by email each affected car owner (in each owner's mail locale) indicating
     * whether the rejection targeted only the model or both brand and model, but for a deactivated car.
     *
     * @throws ar.edu.itba.paw.exception.car.CarModelNotFoundException when the model does not exist
     * @throws ar.edu.itba.paw.exception.car.CatalogEntryValidatedException when the model is already approved
     * @throws ar.edu.itba.paw.exception.admin.AdminPromoterNotAdminException when {@code actingAdminId} is not
     *         an admin
     */
    void rejectCatalogEntry(long modelId, long actingAdminId);

    Page<User> listUsers(int page, int pageSize, Boolean blocked, String role, String query);

    /** Admin catalog filtered by {@code statuses} (empty means every status). */
    Page<CarWithCover> listCars(Collection<Car.Status> statuses, int page, int pageSize);

    /** The cards of the cars of that same page of {@link #listCars}. */
    Page<CarCardWithMarket> listCarCards(Collection<Car.Status> statuses, int page, int pageSize);

    Page<ReservationCard> listAllReservations(ReservationSearchCriteria criteria);

    Optional<Reservation> getReservationById(long reservationId);

    /** One page (zero-based {@code page}) of the chat of a reservation, oldest first. */
    List<ReservationMessageDto> getAdminChatMessages(long reservationId, int page, int pageSize);

    List<ReservationMessageDto> getChatMessagesAfter(long reservationId, long afterMessageId, int limit);

    long countReservationMessages(long reservationId);
}
