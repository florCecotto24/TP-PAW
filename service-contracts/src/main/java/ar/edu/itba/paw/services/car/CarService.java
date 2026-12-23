package ar.edu.itba.paw.services.car;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.dto.GalleryMediaUpload;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarPatchCommand;
import ar.edu.itba.paw.models.dto.car.CarWithCover;
import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;

/**
 * Cars: publishing, the owner's cards, status changes, the insurance document and what the admin does to them.
 * The public browse and search are in {@link CarSearchService}.
 */
public interface CarService {

    /**
     * Creates a car (linked to the given catalog model), saves its pictures, and optionally stores an
     * insurance document in one transaction. Duplicate plate check is performed here. The car is
     * {@link Car.Status#ACTIVE} when it has all it needs (owner CBU and identity file, insurance, model
     * and photo), and {@link Car.Status#LACK_DOC} otherwise. An insurance that is not an image nor a PDF
     * is rejected, as when it is uploaded later, and no car is created.
     * {@code description} is optional free-text (max 200 chars) and may be {@code null}.
     * {@code year} is optional manufacture year (1886 .. current year).
     */
    Car publishCar(
            long ownerId,
            String plate,
            long carModelId,
            Integer year,
            Car.Powertrain powertrain,
            Car.Transmission transmission,
            String description,
            List<GalleryMediaUpload> galleryMedia,
            String insuranceFilename,
            String insuranceContentType,
            byte[] insuranceData);

    /** Whether the user owns a car, in any status, of that catalog model. */
    boolean ownsCarOfModel(long ownerId, long modelId);

    /** Whether the user owns a car, in any status, of some model of that brand. */
    boolean ownsCarOfBrand(long ownerId, long brandId);

    /** Loads a car by primary key when present. */
    Optional<Car> getCarById(final long id);

    /**
     * Serializes reservation creates/edits for one car. Must run in the same transaction as the
     * subsequent overlap check and insert.
     */
    void lockForReservationWrite(long carId);

    /**
     * Locks the owner and then the car, the order every change of the owner's documents uses, before reading what
     * decides whether the car may be on the market. Does nothing when the car does not exist.
     */
    void lockForStatusWrite(long carId);

    /**
     * Locks the car row until the transaction ends, so gallery uploads for that car run one at a time
     * (each reads the last {@code displayOrder} and inserts the next one). Locks the owner's row first:
     * storing a video share-locks it, and whoever locks both takes the user before the car.
     *
     * @throws ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException when the car is deactivated
     */
    void lockForGalleryWrite(long ownerId, long carId);

    /**
     * Cars of the owner that match the filters, paginated. The public listing (only {@code ACTIVE} cars) is
     * empty while the owner is blocked.
     */
    Page<CarCardWithMarket> getOwnerCarCards(OwnerCarSearchCriteria criteria);

    /**
     * The same card of the car that the lists return, whatever its status. Who may see it is up to the caller.
     *
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when the car does not exist
     */
    CarCardWithMarket getCarCard(long carId);

    /**
     * The owner's pause: a {@link Car.Status#PAUSED} car goes back to {@link Car.Status#ACTIVE} if it has every
     * {@link CarActivationRequirement}, or to {@link Car.Status#UNAVAILABLE} if it also has no bookable day nor a
     * reservation waiting for its payment; an {@link Car.Status#ACTIVE}, {@link Car.Status#LACK_DOC} or
     * {@link Car.Status#UNAVAILABLE} one is paused, and stays so until its owner resumes it.
     *
     * @return the new {@link Car.Status} after the toggle
     * @throws ar.edu.itba.paw.exception.car.CarLastPictureException when the car to resume has no photo
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when another requirement is missing or the
     *         car's current status does not allow toggling (e.g. {@code DEACTIVATED}, {@code ADMIN_PAUSED})
     */
    Car.Status toggleCarStatus(long ownerId, long carId);

    /**
     * Puts an {@link Car.Status#UNAVAILABLE} car that has a bookable day again on the market, or in
     * {@link Car.Status#LACK_DOC} when it misses a {@link CarActivationRequirement}. Any other car stays as it is.
     */
    void republishIfBookable(long carId, Instant now);

    /**
     * Moves a {@link Car.Status#LACK_DOC} car to {@link Car.Status#ACTIVE} when it has every
     * {@link CarActivationRequirement} and its owner is not blocked. Any other car stays as it is.
     */
    void activateIfComplete(long carId);

    /**
     * Permanently deactivates a car (owner-initiated terminal state).
     *
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when {@code ownerId} has no such car, or it is
     *     already deactivated
     * @throws ar.edu.itba.paw.exception.car.CarHasActiveReservationsException when the car still has pending,
     *     accepted or started reservations (the owner must cancel them first)
     */
    void deactivateCar(long ownerId, long carId);

    /**
     * Deactivates every car of {@code ownerId} that is not deactivated yet, for an account being deleted.
     * Each car is locked and re-read first, so a reservation being created on it finishes before.
     */
    void deactivateAllCarsOfOwner(long ownerId);

    /**
     * For each car of the owner whose status is {@link Car.Status#ACTIVE},
     * transitions it to {@link Car.Status#LACK_DOC} and sends one email per affected car to the owner.
     * {@link Car.Status#PAUSED}, {@link Car.Status#ADMIN_PAUSED} and {@link Car.Status#DEACTIVATED}
     * are left unchanged so the owner's prior intent is preserved when docs are restored.
     */
    List<Long> pauseCarsForMissingCbu(long ownerId);

    /**
     * Re-activates cars that were demoted only for missing CBU ({@link Car.Status#LACK_DOC} →
     * {@link Car.Status#ACTIVE}), after a valid CBU is stored.
     */
    void resumeCarsForRestoredCbu(long ownerId);

    /**
     * For each car of the owner whose status is {@link Car.Status#ACTIVE},
     * transitions it to {@link Car.Status#LACK_DOC} and sends one email per affected car to the owner
     * when the identity document is cleared from the profile.
     * {@link Car.Status#PAUSED}, {@link Car.Status#ADMIN_PAUSED} and {@link Car.Status#DEACTIVATED}
     * are left unchanged.
     */
    List<Long> pauseCarsForMissingIdentity(long ownerId);

    /**
     * Re-activates cars demoted for missing identity ({@link Car.Status#LACK_DOC} →
     * {@link Car.Status#ACTIVE}) after an identity document is stored again
     * (still requires insurance and a valid CBU).
     */
    void resumeCarsForRestoredIdentity(long ownerId);

    /**
     * The insurance document of the car, or empty when it has none.
     *
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when the car does not exist
     */
    Optional<BinaryContent> findCarInsuranceDocument(long carId);

    /**
     * Stores an insurance document for the car (one slot per car). Re-uploading replaces any previous file.
     * When the car is in {@link Car.Status#LACK_DOC} solely because of the missing insurance, it transitions
     * back to {@link Car.Status#ACTIVE}.
     *
     * @return {@code true} when the car had no document, {@code false} when this one replaced it
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when {@code ownerId} has no such car
     * @throws ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException when the car is deactivated
     */
    boolean uploadValidatedCarInsuranceDocument(long ownerId, long carId, String originalFilename, String contentType, byte[] data);

    /**
     * Clears the insurance file reference for the car. When the car is {@link Car.Status#ACTIVE},
     * demotes it to {@link Car.Status#LACK_DOC}; {@link Car.Status#PAUSED} and other non-market
     * statuses are left as-is.
     *
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when {@code ownerId} has no such car
     * @throws ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException when the car is deactivated
     */
    void clearCarInsuranceDocument(long ownerId, long carId);

    /**
     * Updates the minimum rental days for a car via dirty-checking.
     *
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when {@code days} is below one, or raises the
     *         minimum above the length of a period the car still offers
     */
    void updateMinimumRentalDays(long carId, int days);

    /** Persists the car's average rating with its row locked; {@code null} clears the value. */
    void updateRatingAvg(long carId, BigDecimal average);

    /**
     * Applies a {@code PATCH /cars/{id}} body in one transaction: the model, the status transition, the description
     * and the minimum rental days, in that order, so a failing field leaves none of the others behind. Each
     * status target is checked here against whoever may request it.
     *
     * @return the car as the patch left it
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when the car does not exist
     * @throws ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException when the car is deactivated
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when the transition is not allowed, or the
     *         minimum rental days are below one or longer than a period the car still offers
     * @throws ar.edu.itba.paw.exception.admin.AdminPromoterNotAdminException when admin-only targets
     *         are requested by a non-admin caller
     */
    CarWithCover patchCar(long carId, CarPatchCommand patch, long actingUserId);

    // -----------------------------------------------------------------------------------------------------------
    // Admin-orchestrated operations on car rows.
    //
    // These methods exist so that {@link AdminService} can mutate car state without bypassing the layering rule
    // "each service may only call its own DAO". They are intentionally narrow: the calling {@link AdminService}
    // owns the surrounding admin policy (e.g. forbidding pausing an admin-owned car, cascading reservation
    // cancellations, sending notification emails).
    // -----------------------------------------------------------------------------------------------------------

    /** Admin-only: paginated catalog filtered by {@code statuses} (empty means every status). */
    Page<CarWithCover> findAllCarsPaginated(Collection<Car.Status> statuses, int page, int pageSize);

    /** Admin-only: the cards of the cars of that same page of {@link #findAllCarsPaginated}. */
    Page<CarCardWithMarket> findAllCarCardsPaginated(Collection<Car.Status> statuses, int page, int pageSize);

    /**
     * Admin-only: transitions the car to {@link Car.Status#ADMIN_PAUSED}, keeping the status it had. Throws when
     * the car does not exist.
     *
     * @return {@code false} when an admin had already paused it, and nothing changed
     */
    boolean markCarAsAdminPaused(long carId);

    /**
     * Admin-only: takes a car out of {@link Car.Status#ADMIN_PAUSED}, back to {@link Car.Status#PAUSED} or
     * {@link Car.Status#UNAVAILABLE} if that is how the admin found it; otherwise to {@link Car.Status#ACTIVE}. A car
     * that misses a {@link CarActivationRequirement}, unless paused, goes to {@link Car.Status#LACK_DOC}. The pause
     * cancels reservations, so {@link #republishIfBookable} applies to one left unavailable. Throws when the car is
     * not currently admin-paused.
     */
    void releaseAdminCarPause(long carId);

    /**
     * Admin-only: takes the rejected models away from their cars, moving {@code updatedAt}. An
     * {@link Car.Status#ACTIVE} or {@link Car.Status#UNAVAILABLE} car goes to {@link Car.Status#LACK_DOC}; any other
     * keeps its status. Locks only the cars, in id order.
     *
     * @return the cars that lost their model, by the id of that model
     */
    Map<Long, List<Car>> clearCarModels(Collection<Long> modelIds);

    /** Admin-only: moves {@code updatedAt} of every car of the model, which can be booked from now on, so a
     *  conditional GET no longer answers 304; returns those cars. Locks only the cars, in id order. Once
     *  the approval commits, an {@link Car.Status#UNAVAILABLE} one with bookable days leaves that status, as
     *  {@link #republishIfBookable} does. */
    List<Car> markModelValidated(long modelId);

    /**
     * Up to {@code limit} ids of the cars in that status with an id greater than {@code afterId} ({@code null} to
     * start), by ascending id: the pages of the daily sweep.
     */
    List<Long> findCarIdsByStatusAfter(Car.Status status, Long afterId, int limit);

    /**
     * Moves the car to {@code newStatus} only if it is in {@code expected}, read again under its lock; {@code true}
     * when it did. It checks nothing else: the caller decides.
     */
    boolean updateCarStatusIfCurrent(long carId, Car.Status newStatus, Car.Status expected);
}
