package ar.edu.itba.paw.services.car;


import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ar.edu.itba.paw.dto.GalleryMediaUpload;
import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;
import ar.edu.itba.paw.exception.admin.AdminPromoterNotAdminException;
import ar.edu.itba.paw.exception.car.CarHasActiveReservationsException;
import ar.edu.itba.paw.exception.car.CarLastPictureException;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CarNotAdminPausedException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.exception.car.DuplicatePlateException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarModelPriceSample;
import ar.edu.itba.paw.models.dto.car.CarPatchCommand;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.dto.car.CarWithCover;
import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.email.listing.CarPausedMissingCbuOwnerEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarPausedMissingIdentityOwnerEmailPayload;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.models.util.rules.CbuRules;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;
import ar.edu.itba.paw.models.util.search.CarSearchRequest;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;
import ar.edu.itba.paw.persistence.car.CarDao;
import ar.edu.itba.paw.persistence.car.CarSearchDao;

import ar.edu.itba.paw.services.email.EmailService;
import ar.edu.itba.paw.services.file.StoredFileService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.services.user.UserLocaleService;
import ar.edu.itba.paw.services.user.UserService;
@Service
public class CarServiceImpl implements CarService {

    private static final Logger LOGGER = LoggerFactory.getLogger(CarServiceImpl.class);

    /** SQLState shared by PostgreSQL and HSQLDB. */
    private static final String FOREIGN_KEY_VIOLATION = "23503";

    private static final int EXHAUSTION_SWEEP_BATCH_SIZE = 200;

    private static final Set<Car.Status> NOT_DEACTIVATED_STATUSES =
            Collections.unmodifiableSet(EnumSet.complementOf(EnumSet.of(Car.Status.DEACTIVATED)));

    private static final Set<Car.Status> PAUSABLE_BY_OWNER_STATUSES = Collections.unmodifiableSet(
            EnumSet.of(Car.Status.ACTIVE, Car.Status.LACK_DOC, Car.Status.UNAVAILABLE));

    private final CarDao carDao;
    private final CarSearchDao carSearchDao;
    private final UserService userService;
    private final UserLocaleService userLocaleService;
    private final CarAvailabilityService carAvailabilityService;
    private final EmailService emailService;
    private final StoredFileService storedFileService;
    private final CarSearchService carSearchService;
    private final AdminService adminService;
    private final CarListingPolicyService carListingPolicyService;
    private final CarMarketInsightService carMarketInsightService;
    private final CarGalleryMediaService carGalleryMediaService;
    private final CarExhaustionRowProcessor carExhaustionRowProcessor;
    private final ReservationService reservationService;
    private final CarModelService carModelService;
    private final CarPictureService carPictureService;
    private final Clock clock;

    @Autowired
    public CarServiceImpl(
            final CarDao carDao,
            final CarSearchDao carSearchDao,
            final UserService userService,
            final UserLocaleService userLocaleService,
            @Lazy final CarAvailabilityService carAvailabilityService,
            final EmailService emailService,
            final StoredFileService storedFileService,
            @Lazy final CarSearchService carSearchService,
            @Lazy final AdminService adminService,
            final CarListingPolicyService carListingPolicyService,
            final CarMarketInsightService carMarketInsightService,
            final CarGalleryMediaService carGalleryMediaService,
            final CarExhaustionRowProcessor carExhaustionRowProcessor,
            @Lazy final ReservationService reservationService,
            final CarModelService carModelService,
            final CarPictureService carPictureService,
            final Clock clock) {
        this.carDao = carDao;
        this.carSearchDao = carSearchDao;
        this.userService = userService;
        this.userLocaleService = userLocaleService;
        this.carAvailabilityService = carAvailabilityService;
        this.emailService = emailService;
        this.storedFileService = storedFileService;
        this.carSearchService = carSearchService;
        this.adminService = adminService;
        this.carListingPolicyService = carListingPolicyService;
        this.carMarketInsightService = carMarketInsightService;
        this.carGalleryMediaService = carGalleryMediaService;
        this.carExhaustionRowProcessor = carExhaustionRowProcessor;
        this.reservationService = reservationService;
        this.carModelService = carModelService;
        this.carPictureService = carPictureService;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Car createCar(
            final long ownerId,
            final String plate,
            final long carModelId,
            final Integer year,
            final Car.Powertrain powertrain,
            final Car.Transmission transmission) {
        if (carDao.existsByOwnerAndPlate(ownerId, plate)) {
            throw new DuplicatePlateException(plate);
        }
        return insertCar(ownerId, plate, carModelId, year, powertrain, transmission);
    }

    /** What another transaction may take meanwhile is the plate or, by deleting it, the model. */
    private Car insertCar(
            final long ownerId,
            final String plate,
            final long carModelId,
            final Integer year,
            final Car.Powertrain powertrain,
            final Car.Transmission transmission) {
        try {
            return carDao.createCar(ownerId, plate, carModelId, year, powertrain, transmission);
        } catch (final EmptyResultDataAccessException ex) {
            throw new CarModelNotFoundException(carModelId, ex);
        } catch (final DataIntegrityViolationException ex) {
            if (isForeignKeyViolation(ex)) {
                throw new CarModelNotFoundException(carModelId, ex);
            }
            throw DuplicatePlateException.wrapping(plate, ex);
        }
    }

    private static boolean isForeignKeyViolation(final DataIntegrityViolationException ex) {
        for (Throwable cause = ex.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException) {
                return FOREIGN_KEY_VIOLATION.equals(sqlException.getSQLState());
            }
        }
        return false;
    }

    @Override
    @Transactional
    public Car publishCar(
            final long ownerId,
            final String plate,
            final long carModelId,
            final Integer year,
            final Car.Powertrain powertrain,
            final Car.Transmission transmission,
            final String description,
            final List<GalleryMediaUpload> galleryMedia,
            final String insuranceFilename,
            final String insuranceContentType,
            final byte[] insuranceData) {
        // Defense-in-depth: the UI hides the publish entry point and the controller redirects blocked
        // owners away from GET /publish-car. A direct POST still needs the same guard because the form
        // could be replayed from a cached page or hit via cURL.
        final User owner = userService.getUserByIdForUpdate(ownerId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        carListingPolicyService.requireOwnerNotBlocked(ownerId);
        if (carDao.existsByOwnerAndPlate(ownerId, plate)) {
            throw new DuplicatePlateException(plate);
        }
        if (carGalleryMediaService.countNonEmptyGalleryUploads(galleryMedia) < 1
                || !carGalleryMediaService.hasNonEmptyImageUpload(galleryMedia)) {
            throw new CarValidationException(MessageKeys.CAR_GALLERY_PICTURES_REQUIRED);
        }
        final Car car = insertCar(ownerId, plate, carModelId, year, powertrain, transmission);
        if (description != null && !description.isBlank()) {
            car.setDescription(description.strip());
        }
        carGalleryMediaService.attachGalleryMedia(ownerId, car.getId(), galleryMedia, 1);
        if (insuranceData != null && insuranceData.length > 0) {
            final StoredFile stored = storedFileService.create(
                    ownerId,
                    insuranceFilename != null ? insuranceFilename : "insurance",
                    insuranceContentType != null ? insuranceContentType : "application/octet-stream",
                    insuranceData);
            // Dirty-check the managed entity — avoid PESSIMISTIC_WRITE find on a row that may
            // not be flushed yet (StaleObjectStateException right after createCar).
            car.setInsuranceFile(stored);
        }
        car.setStatus(statusByRequirements(car, owner));
        car.setUpdatedAt(OffsetDateTime.now(clock));
        return car;
    }


    @Override
    @Transactional(readOnly = true)
    public boolean existsByOwnerAndPlate(final long ownerId, final String plate) {
        return carDao.existsByOwnerAndPlate(ownerId, plate);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean ownsCarOfModel(final long ownerId, final long modelId) {
        return carDao.existsByOwnerAndModel(ownerId, modelId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean ownsCarOfBrand(final long ownerId, final long brandId) {
        return carDao.existsByOwnerAndBrand(ownerId, brandId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Car> getCarById(final long id) {
        return carDao.getCarById(id);
    }

    @Override
    @Transactional
    public void lockForReservationWrite(final long carId) {
        carDao.lockForReservationWrite(carId);
    }

    @Override
    @Transactional
    public void lockForStatusWrite(final long carId) {
        carDao.getCarById(carId).ifPresent(car -> {
            userService.getUserByIdForUpdate(car.getOwnerId());
            carDao.lockForReservationWrite(carId);
        });
    }

    @Override
    @Transactional
    public void lockForGalleryWrite(final long ownerId, final long carId) {
        userService.getUserByIdForUpdate(ownerId);
        carDao.getCarByIdForUpdate(carId).ifPresent(car -> car.setUpdatedAt(OffsetDateTime.now(clock)));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarCardWithMarket> getOwnerCarCards(final OwnerCarSearchCriteria criteria) {
        // Same rule as public browse: a blocked owner's cars are not on offer.
        if (criteria.isPublicListing()
                && userService.getUserById(criteria.getOwnerId()).map(User::isBlocked).orElse(false)) {
            return new Page<>(List.of(), criteria.getPage(), criteria.getPageSize(), 0L);
        }
        return withMarketContext(carDao.getOwnerCarCards(criteria));
    }

    @Override
    @Transactional(readOnly = true)
    public CarCardWithMarket getCarCard(final long carId) {
        final List<CarCard> cards = carDao.findCarCards(List.of(carId));
        if (cards.isEmpty()) {
            throw new CarNotFoundException(carId);
        }
        return new CarCardWithMarket(
                cards.get(0), carMarketInsightService.resolveConsumerPriceMarketContexts(cards).get(carId));
    }

    private Page<CarCardWithMarket> withMarketContext(final Page<CarCard> cards) {
        return CarCardWithMarket.page(
                cards, carMarketInsightService.resolveConsumerPriceMarketContexts(cards.getContent()));
    }

    @Override
    @Transactional
    public Car.Status toggleCarStatus(final long ownerId, final long carId) {
        lockForStatusWrite(carId);
        final Optional<Car> carOpt = carDao.getCarById(carId);
        if (carOpt.isEmpty() || carOpt.get().getOwnerId() != ownerId) {
            throw new CarValidationException(MessageKeys.CAR_NOT_FOUND);
        }
        final Car car = carOpt.get();
        final Car.Status current = car.getStatus();
        final Car.Status newCarStatus;
        if (PAUSABLE_BY_OWNER_STATUSES.contains(current)) {
            newCarStatus = Car.Status.PAUSED;
        } else if (current == Car.Status.PAUSED) {
            final User owner = car.getOwner();
            carListingPolicyService.findMissingActivationRequirement(car, owner).ifPresent(missing -> {
                throw activationRejected(carId, missing);
            });
            // Blocked owners (e.g. unpaid refund proofs) cannot resume their own listings.
            if (owner.isBlocked()) {
                throw new CarValidationException(MessageKeys.CAR_ACTIVATE_OWNER_BLOCKED);
            }
            newCarStatus = Car.Status.ACTIVE;
        } else {
            throw new CarValidationException(MessageKeys.CAR_INVALID_STATUS_TRANSITION);
        }
        carDao.setCarStatus(carId, newCarStatus);
        return newCarStatus;
    }

    @Override
    @Transactional
    public void republishIfBookable(final long carId, final Instant now) {
        carExhaustionRowProcessor.republishIfBookable(carId, now);
    }

    @Override
    @Transactional
    public void activateIfComplete(final long carId) {
        lockForStatusWrite(carId);
        carDao.getCarById(carId)
                .filter(car -> car.getStatus() == Car.Status.LACK_DOC && !car.getOwner().isBlocked())
                .filter(car -> statusByRequirements(car, car.getOwner()) == Car.Status.ACTIVE)
                .ifPresent(car -> carDao.updateCarStatusIfCurrent(carId, Car.Status.ACTIVE, Car.Status.LACK_DOC));
    }

    @Override
    @Transactional
    public void deactivateCar(final long ownerId, final long carId) {
        // The booking lock serializes this with reservation creation: either the booking commits first and
        // is found below, or it sees the car DEACTIVATED and is rejected.
        carDao.lockForReservationWrite(carId);
        final Optional<Car> carOpt = carDao.getCarById(carId);
        if (carOpt.isEmpty() || carOpt.get().getOwnerId() != ownerId
                || carOpt.get().getStatus() == Car.Status.DEACTIVATED) {
            throw new CarNotFoundException(carId);
        }
        if (!reservationService.findBlockingReservationsByCarId(carId).isEmpty()) {
            throw new CarHasActiveReservationsException(carId);
        }
        carDao.setCarStatus(carId, Car.Status.DEACTIVATED);
    }

    @Override
    @Transactional
    public void deactivateAllCarsOfOwner(final long ownerId) {
        final List<Car> cars = new ArrayList<>(carDao.findCarsByOwnerAndStatuses(ownerId, NOT_DEACTIVATED_STATUSES));
        // Always lock in the same order, so two transactions locking several of these cars cannot deadlock.
        cars.sort(Comparator.comparingLong(Car::getId));
        for (final Car car : cars) {
            final Optional<Car> locked = carDao.getCarByIdForUpdate(car.getId());
            if (locked.isPresent() && locked.get().getStatus() != Car.Status.DEACTIVATED) {
                carDao.setCarStatus(car.getId(), Car.Status.DEACTIVATED);
            }
        }
    }

    @Override
    @Transactional
    public CarWithCover patchCar(final long carId, final CarPatchCommand patch, final long actingUserId) {
        if (patch.getStatus() == null && patch.getModelId() == null) {
            carDao.lockForReservationWrite(carId);
        } else {
            lockForStatusWrite(carId);
        }
        if (patch.getModelId() != null) {
            chooseModel(carId, patch.getModelId(), actingUserId);
        }
        if (patch.getStatus() != null) {
            applyStatusTransition(carId, patch.getStatus(), actingUserId);
        }
        if (patch.getDescription() != null) {
            updateDescription(carId, patch.getDescription());
        }
        if (patch.getMinimumRentalDays() != null) {
            updateMinimumRentalDays(carId, patch.getMinimumRentalDays());
        }
        final Car patched = carDao.getCarById(carId).orElseThrow(() -> new CarNotFoundException(carId));
        return new CarWithCover(
                patched, carPictureService.findCoverPictureIdsByCarIds(List.of(carId)).get(carId));
    }

    /** Any model of the catalog, as when publishing: an admin who chooses a pending one approves it. */
    private void chooseModel(final long carId, final long modelId, final long actingUserId) {
        final Car car = carDao.getCarById(carId).orElseThrow(() -> new CarNotFoundException(carId));
        carListingPolicyService.requireOwnerNotBlocked(car.getOwnerId());
        if (car.getStatus() == Car.Status.DEACTIVATED) {
            throw new CarStatusTransitionConflictException(carId);
        }
        if (car.getCarModel().isPresent()) {
            throw new CarValidationException(MessageKeys.CAR_MODEL_ALREADY_SET);
        }
        final CarModel model = carModelService.findById(modelId)
                .orElseThrow(() -> new CarModelNotFoundException(modelId));
        if (!model.isValidated() && isAdmin(actingUserId)) {
            adminService.validateCatalogEntry(modelId, actingUserId);
        }
        try {
            carDao.updateModel(carId, modelId);
        } catch (final DataIntegrityViolationException ex) {
            if (isForeignKeyViolation(ex)) {
                throw new CarModelNotFoundException(modelId, ex);
            }
            throw ex;
        }
        activateIfComplete(carId);
    }

    private void applyStatusTransition(
            final long carId,
            final Car.Status target,
            final long actingUserId) {
        final Car car = carDao.getCarById(carId)
                .orElseThrow(() -> new CarNotFoundException(carId));
        assertStatusPatchAuthorized(car, target, actingUserId);
        switch (target) {
            case ACTIVE -> {
                if (car.getStatus() == Car.Status.ADMIN_PAUSED) {
                    adminService.adminResumeCar(carId, actingUserId);
                } else {
                    if (car.getStatus() != Car.Status.PAUSED) {
                        throw new CarStatusTransitionConflictException(carId);
                    }
                    toggleCarStatus(actingUserId, carId);
                }
            }
            case PAUSED -> {
                if (!PAUSABLE_BY_OWNER_STATUSES.contains(car.getStatus())) {
                    throw new CarStatusTransitionConflictException(carId);
                }
                toggleCarStatus(actingUserId, carId);
            }
            case ADMIN_PAUSED -> adminService.adminPauseCar(carId, actingUserId);
            case DEACTIVATED -> throw new CarStatusTransitionConflictException(carId);
            default -> throw new CarStatusTransitionConflictException(carId);
        }
    }

    private void assertStatusPatchAuthorized(
            final Car car,
            final Car.Status target,
            final long actingUserId) {
        final boolean actingUserIsAdmin = isAdmin(actingUserId);
        switch (target) {
            case ACTIVE -> {
                if (car.getStatus() == Car.Status.ADMIN_PAUSED) {
                    if (!actingUserIsAdmin) {
                        throw new AdminPromoterNotAdminException();
                    }
                } else {
                    assertOwnerChangesStatus(car, actingUserId, actingUserIsAdmin);
                }
            }
            case PAUSED, DEACTIVATED -> assertOwnerChangesStatus(car, actingUserId, actingUserIsAdmin);
            case ADMIN_PAUSED -> {
                if (!actingUserIsAdmin) {
                    throw new AdminPromoterNotAdminException();
                }
            }
            default -> throw new CarValidationException(MessageKeys.CAR_INVALID_STATUS_TRANSITION);
        }
    }

    /** An admin sees every car, so what they may not do is forbidden; for anyone else the car does not exist. */
    private static void assertOwnerChangesStatus(
            final Car car, final long actingUserId, final boolean actingUserIsAdmin) {
        if (car.getOwnerId() != actingUserId) {
            throw new CarValidationException(
                    actingUserIsAdmin ? MessageKeys.CAR_STATUS_TRANSITION_FORBIDDEN : MessageKeys.CAR_NOT_FOUND);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarCardWithMarket> findSimilarCarCards(final long carId, final int page, final int pageSize) {
        return withMarketContext(carSearchDao.findSimilarCarCards(
                carId, page, pageSize, carSearchService.publicBrowseMinBookableWallDate()));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarCard> getCheapestCarCards(final int page, final int pageSize) {
        // Home browse intentionally does not exclude the viewer's own cars: owners want to see
        // how their own listings render alongside the rest of the catalog.
        // Bookable eligibility is the DAO SQL predicate (some day still offered from browseWallDate on):
        // one COUNT + one ID page, memory O(pageSize) — no JVM catalogue materialisation.
        final LocalDate minBookableWallDate = carSearchService.publicBrowseMinBookableWallDate();
        return carSearchDao.getCheapestCarCards(page, pageSize, minBookableWallDate, null);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarCard> getMostRecentCarCards(final int page, final int pageSize) {
        final LocalDate minBookableWallDate = carSearchService.publicBrowseMinBookableWallDate();
        return carSearchDao.getMostRecentCarCards(page, pageSize, minBookableWallDate, null);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarCard> searchCarCards(final CarSearchCriteria criteria) {
        // When browseWallDate is set (no explicit rider range), CarJpaDao applies the same
        // EXISTS/JOIN bookable predicate on COUNT and the ID page — totals match the page.
        return carSearchDao.searchCarCards(criteria);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarCardWithMarket> browseCarCards(final CarSearchRequest request) {
        return withMarketContext(findBrowsedCards(request));
    }

    private Page<CarCard> findBrowsedCards(final CarSearchRequest request) {
        if (request.hasNoFilters()) {
            if ("price,asc".equals(request.getSort())) {
                return getCheapestCarCards(request.getPage(), request.getUiPageSize());
            }
            if ("date,desc".equals(request.getSort())) {
                return getMostRecentCarCards(request.getPage(), request.getUiPageSize());
            }
        }
        return searchCarCards(buildSearchCriteria(request));
    }

    /**
     * Deliberately NOT {@code @Transactional}: delegates to criteria builder (no persistence here).
     */
    @Override
    public CarSearchCriteria buildSearchCriteria(final CarSearchRequest request) {
        return carSearchService.buildSearchCriteria(request);
    }

    /**
     * Deliberately NOT {@code @Transactional}: delegates to criteria builder (no persistence here).
     */
    @Override
    public OwnerCarSearchCriteria buildOwnerCarSearchCriteria(
            final long ownerId,
            final List<Car.Type> category,
            final List<Car.Transmission> transmission,
            final List<Car.Powertrain> powertrain,
            final BigDecimal priceMin,
            final BigDecimal priceMax,
            final List<Car.Status> carStatus,
            final List<MinimumRating> rating,
            final String textQuery,
            final int page,
            final int pageSize,
            final String sort) {
        return carSearchService.buildOwnerCarSearchCriteria(
                ownerId, category, transmission, powertrain, priceMin, priceMax,
                carStatus, rating, textQuery, page, pageSize, sort);
    }

    /**
     * Deliberately NOT {@code @Transactional}: delegates to criteria builder (no persistence here).
     */
    @Override
    public OwnerCarSearchCriteria buildOwnerCarSearchCriteria(
            final long ownerId,
            final List<Car.Type> category,
            final List<Car.Transmission> transmission,
            final List<Car.Powertrain> powertrain,
            final BigDecimal priceMin,
            final BigDecimal priceMax,
            final List<Car.Status> carStatus,
            final List<MinimumRating> rating,
            final String textQuery,
            final int page,
            final int pageSize,
            final String sort,
            final Long excludeCarId) {
        return carSearchService.buildOwnerCarSearchCriteria(
                ownerId, category, transmission, powertrain, priceMin, priceMax,
                carStatus, rating, textQuery, page, pageSize, sort, excludeCarId);
    }

    /**
     * Deliberately NOT {@code @Transactional}: each change commits on its own in {@link CarExhaustionRowProcessor};
     * an outer TX would hold the connection for the whole catalog scan and roll back every change on a single
     * failure.
     */
    @Override
    public int refreshExhaustedCars(final Instant now) {
        final int exhausted = sweepCars(Car.Status.ACTIVE, now, (carId, bookable) ->
                !bookable && carExhaustionRowProcessor.markUnavailableIfExhausted(carId, now));
        final int republished = sweepCars(Car.Status.UNAVAILABLE, now, (carId, bookable) ->
                bookable && carExhaustionRowProcessor.republishIfBookable(carId, now));
        LOGGER.atInfo()
                .addArgument(exhausted)
                .addArgument(republished)
                .log("Car exhaustion sweep: {} active cars ran out of bookable days, {} unavailable cars got some back");
        return exhausted + republished;
    }

    @FunctionalInterface
    private interface CarSweepStep {
        boolean apply(long carId, boolean bookable);
    }

    private int sweepCars(final Car.Status status, final Instant now, final CarSweepStep step) {
        Long afterId = null;
        int changed = 0;
        while (true) {
            final List<Long> carIds = carDao.findCarIdsByStatusAfter(status, afterId, EXHAUSTION_SWEEP_BATCH_SIZE);
            if (carIds.isEmpty()) {
                return changed;
            }
            afterId = carIds.get(carIds.size() - 1);
            changed += sweepBatch(carIds, status, now, step);
            if (carIds.size() < EXHAUSTION_SWEEP_BATCH_SIZE) {
                return changed;
            }
        }
    }

    private int sweepBatch(
            final List<Long> carIds, final Car.Status status, final Instant now, final CarSweepStep step) {
        final Map<Long, Boolean> bookableByCarId;
        try {
            // One batch per page: two queries in all, not two per car.
            bookableByCarId = carAvailabilityService.hasRiderBookableSegmentsByCarIds(carIds, now);
        } catch (final RuntimeException e) {
            LOGGER.atError().setCause(e).addArgument(carIds.size()).addArgument(status).addArgument(carIds.get(0))
                    .log("Failed to read the bookable days of a batch of {} cars in status {} from id={} on");
            return 0;
        }
        int changed = 0;
        for (final Long carId : carIds) {
            try {
                if (step.apply(carId, bookableByCarId.getOrDefault(carId, false))) {
                    changed++;
                }
            } catch (final RuntimeException e) {
                LOGGER.atError().setCause(e).addArgument(carId).addArgument(status)
                        .log("Failed to sweep the car id={} in status {}");
            }
        }
        return changed;
    }

    @Override
    @Transactional
    public List<Long> pauseCarsForMissingCbu(final long ownerId) {
        return pauseActiveCarsToLackDoc(ownerId, (owner, car, locale) ->
                emailService.sendListingPausedDueToMissingCbu(CarPausedMissingCbuOwnerEmailPayload.builder()
                        .messageLocale(locale)
                        .ownerEmail(owner.getEmail())
                        .ownerFullName(owner.getForename() + " " + owner.getSurname())
                        .vehicleLabel(carLabel(car))
                        .carId(car.getId())
                        .build()));
    }

    @Override
    @Transactional
    public void resumeCarsForRestoredCbu(final long ownerId) {
        resumeEligibleLackDocCars(ownerId);
    }

    @Override
    @Transactional
    public List<Long> pauseCarsForMissingIdentity(final long ownerId) {
        return pauseActiveCarsToLackDoc(ownerId, (owner, car, locale) ->
                emailService.sendListingPausedDueToMissingIdentity(CarPausedMissingIdentityOwnerEmailPayload.builder()
                        .messageLocale(locale)
                        .ownerEmail(owner.getEmail())
                        .ownerFullName(owner.getForename() + " " + owner.getSurname())
                        .vehicleLabel(carLabel(car))
                        .carId(car.getId())
                        .build()));
    }

    @Override
    @Transactional
    public void resumeCarsForRestoredIdentity(final long ownerId) {
        resumeEligibleLackDocCars(ownerId);
    }

    @FunctionalInterface
    private interface ListingPausedMailSender {
        void send(User owner, Car car, Locale locale);
    }

    /**
     * Demotes only {@link Car.Status#ACTIVE} listings to {@link Car.Status#LACK_DOC}.
     * PAUSED / ADMIN_PAUSED / DEACTIVATED stay put so restoring docs cannot reopen a listing
     * the owner (or admin) intentionally left off the market.
     */
    private List<Long> pauseActiveCarsToLackDoc(final long ownerId, final ListingPausedMailSender mailSender) {
        final List<Car> active = carDao.findCarsByOwnerAndStatuses(
                ownerId, List.of(Car.Status.ACTIVE));
        if (active.isEmpty()) {
            return List.of();
        }
        final User owner = userService.getUserById(ownerId).orElse(null);
        if (owner == null) {
            return List.of();
        }
        final String ownerEmail = owner.getEmail();
        if (ownerEmail == null || ownerEmail.isBlank()) {
            return List.of();
        }
        final Locale ownerMailLocale = userLocaleService.resolveMailLocaleFor(owner);
        final List<Long> pausedCarIds = new ArrayList<>();
        for (final Car car : active) {
            carDao.lockForReservationWrite(car.getId());
            if (!carDao.updateCarStatusIfCurrent(car.getId(), Car.Status.LACK_DOC, Car.Status.ACTIVE)) {
                continue;
            }
            pausedCarIds.add(car.getId());
            mailSender.send(owner, car, ownerMailLocale);
        }
        return pausedCarIds;
    }

    private void resumeEligibleLackDocCars(final long ownerId) {
        final List<Car> toResume = carDao.findCarsByOwnerAndStatuses(ownerId, List.of(Car.Status.LACK_DOC));
        final User owner = userService.getUserById(ownerId).orElse(null);
        if (owner == null) {
            return;
        }
        for (final Car car : toResume) {
            carDao.lockForReservationWrite(car.getId());
            if (carListingPolicyService.findMissingActivationRequirement(car, owner).isEmpty()) {
                carDao.updateCarStatusIfCurrent(car.getId(), Car.Status.ACTIVE, Car.Status.LACK_DOC);
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BinaryContent> findCarInsuranceDocument(final long carId) {
        return carDao.getCarById(carId)
                .orElseThrow(() -> new CarNotFoundException(carId))
                .getInsuranceFileId()
                .flatMap(storedFileService::findContentById);
    }

    @Override
    @Transactional
    public boolean uploadValidatedCarInsuranceDocument(
            final long ownerId,
            final long carId,
            final String originalFilename,
            final String contentType,
            final byte[] data) {
        // Before the car: the file insert below share-locks the owner, and identity changes lock owner, then cars.
        final Optional<User> owner = userService.getUserByIdForUpdate(ownerId);
        // Defense-in-depth: insurance upload can promote a LACK_DOC car back to ACTIVE, so a blocked
        // owner could re-introduce a bookable car this way. Reject before touching storage.
        carListingPolicyService.requireOwnerNotBlocked(ownerId);
        // Lock before reading the previous insurance id: a concurrent replacement waits and sees ours.
        final Optional<Car> carOpt = carDao.getCarByIdForUpdate(carId);
        if (carOpt.isEmpty() || carOpt.get().getOwnerId() != ownerId) {
            throw new CarNotFoundException(carId);
        }
        carListingPolicyService.assertInsurancePayloadValid(contentType, data);
        final Car car = carOpt.get();
        final Long previousInsuranceId = car.getInsuranceFileId().orElse(null);
        final StoredFile stored = storedFileService.create(
                ownerId,
                originalFilename != null ? originalFilename : "insurance",
                contentType,
                data);
        carDao.updateInsuranceDocument(carId, stored.getId());
        if (previousInsuranceId != null && previousInsuranceId > 0 && !previousInsuranceId.equals(stored.getId())) {
            storedFileService.deleteById(previousInsuranceId);
        }
        final Car locked = carDao.getCarById(carId).orElse(car);
        if (locked.getStatus() == Car.Status.LACK_DOC
                && owner.isPresent()
                && carListingPolicyService.findMissingActivationRequirement(locked, owner.get()).isEmpty()) {
        return previousInsuranceId == null;
            carDao.updateCarStatusIfCurrent(carId, Car.Status.ACTIVE, Car.Status.LACK_DOC);
        }
    }

    @Override
    @Transactional
    public void clearCarInsuranceDocument(final long ownerId, final long carId) {
        // Lock before reading the previous insurance id (same as the upload).
        final Optional<Car> carOpt = carDao.getCarByIdForUpdate(carId);
        if (carOpt.isEmpty() || carOpt.get().getOwnerId() != ownerId) {
            throw new CarNotFoundException(carId);
        }
        final Car car = carOpt.get();
        final Long previousInsuranceId = car.getInsuranceFileId().orElse(null);
        carDao.clearInsuranceDocument(carId);
        if (previousInsuranceId != null && previousInsuranceId > 0) {
            storedFileService.deleteById(previousInsuranceId);
        }
        final Car locked = carDao.getCarById(carId).orElse(car);
        // Only ACTIVE → LACK_DOC. PAUSED / ADMIN_PAUSED / DEACTIVATED keep their status;
        // toggle / admin release still re-check docs before returning to the market.
        if (locked.getStatus() == Car.Status.ACTIVE) {
            carDao.setCarStatus(carId, Car.Status.LACK_DOC);
        }
    }

    @Override
    @Transactional
    public void updateMinimumRentalDays(final long carId, final int days) {
        if (days < 1) {
            throw new CarValidationException(MessageKeys.CAR_MIN_RENTAL_DAYS_INVALID);
        }
        carDao.updateMinimumRentalDays(carId, days);
    }

    /**
     * The car goes back to the status the admin interrupted, unless it lacks a requirement by now: only the owner's
     * pause does not depend on them.
     */
    private Car.Status statusAfterAdminPause(final Car car) {
        final Car.Status interrupted = car.getStatusBeforeAdminPause().orElse(Car.Status.ACTIVE);
        if (interrupted == Car.Status.PAUSED) {
            return Car.Status.PAUSED;
        }
        final Car.Status next = statusByRequirements(car, car.getOwner());
        return next == Car.Status.ACTIVE && interrupted == Car.Status.UNAVAILABLE ? Car.Status.UNAVAILABLE : next;
    }

    private Car.Status statusByRequirements(final Car car, final User owner) {
        return carListingPolicyService.findMissingActivationRequirement(car, owner).isEmpty()
                ? Car.Status.ACTIVE
                : Car.Status.LACK_DOC;
    }

    private static RydenException activationRejected(final long carId, final CarActivationRequirement missing) {
        return switch (missing) {
            case CBU -> new CarValidationException(
                    MessageKeys.CAR_ACTIVATE_CBU_REQUIRED, CbuRules.REQUIRED_DIGIT_LENGTH);
            case IDENTITY -> new CarValidationException(MessageKeys.CAR_ACTIVATE_IDENTITY_REQUIRED);
            case INSURANCE -> new CarValidationException(MessageKeys.CAR_INSURANCE_INVALID);
            case MODEL -> new CarValidationException(MessageKeys.CAR_ACTIVATE_MODEL_REQUIRED);
            case PHOTO -> new CarLastPictureException(carId);
        };
    }

    private boolean isAdmin(final long userId) {
        return userService.findRolesForUser(userId).contains(UserRole.ADMIN);
    }

    private void updateDescription(final long carId, final String description) {
        final Car car = carDao.getCarById(carId)
                .orElseThrow(() -> new CarNotFoundException(carId));
        if (description != null && !description.isBlank()) {
            car.setDescription(description.strip());
        } else {
            car.setDescription(null);
        }
        car.setUpdatedAt(OffsetDateTime.now(clock));
    }

    @Override
    @Transactional
    public void updateRatingAvg(final long carId, final BigDecimal average) {
        carDao.updateRatingAvg(carId, average);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarWithCover> findAllCarsPaginated(
            final Collection<Car.Status> statuses, final int page, final int pageSize) {
        final Page<Car> cars = carDao.findAllCarsPaginated(statuses, page, pageSize);
        final Map<Long, Long> covers = carPictureService.findCoverPictureIdsByCarIds(idsOf(cars));
        return cars.withContent(cars.getContent().stream()
                .map(car -> new CarWithCover(car, covers.get(car.getId())))
                .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarCardWithMarket> findAllCarCardsPaginated(
            final Collection<Car.Status> statuses, final int page, final int pageSize) {
        final Page<Car> cars = carDao.findAllCarsPaginated(statuses, page, pageSize);
        return withMarketContext(cars.withContent(carDao.findCarCards(idsOf(cars))));
    }

    private static List<Long> idsOf(final Page<Car> cars) {
        return cars.getContent().stream().map(Car::getId).toList();
    }

    @Override
    @Transactional
    public boolean markCarAsAdminPaused(final long carId) {
        // Serialize this status flip against concurrent status transitions and reservation writes on
        // the same car row (same PESSIMISTIC_WRITE lock as lockForReservationWrite). Reentrant when
        // reached through applyStatusTransition, which already holds the lock.
        carDao.lockForReservationWrite(carId);
        final Car car = carDao.getCarById(carId)
                .orElseThrow(() -> new CarNotFoundException(carId));
        if (car.getStatus() == Car.Status.DEACTIVATED) {
            throw new CarValidationException(MessageKeys.CAR_INVALID_STATUS_TRANSITION);
        }
        if (car.getStatus() == Car.Status.ADMIN_PAUSED) {
            return false;
        }
        car.pauseByAdmin();
        car.setUpdatedAt(OffsetDateTime.now(clock));
        return true;
    }

    @Override
    @Transactional
    public void releaseAdminCarPause(final long carId) {
        lockForStatusWrite(carId);
        final Car car = carDao.getCarById(carId)
                .orElseThrow(() -> new CarNotFoundException(carId));
        if (car.getStatus() != Car.Status.ADMIN_PAUSED) {
            throw new CarNotAdminPausedException(carId);
        }
        car.releaseAdminPause(statusAfterAdminPause(car));
        car.setUpdatedAt(OffsetDateTime.now(clock));
        if (car.getStatus() == Car.Status.UNAVAILABLE) {
            republishIfBookable(carId, Instant.now(clock));
        }
    }

    @Override
    @Transactional
    public Map<Long, List<Car>> clearCarModels(final Collection<Long> modelIds) {
        // Never lockForStatusWrite: a rider paying for one of these cars may own another, and holds their own row.
        final List<Long> carIds = carDao.findCarsByModelIds(modelIds).stream().map(Car::getId).toList();
        final Map<Long, List<Car>> clearedByModel = new HashMap<>();
        for (final long carId : carIds) {
            carDao.getCarByIdForUpdate(carId).ifPresent(car -> car.getCarModel()
                    .map(CarModel::getId)
                    .filter(modelIds::contains)
                    .ifPresent(modelId -> {
                        removeModel(car);
                        clearedByModel.computeIfAbsent(modelId, id -> new ArrayList<>()).add(car);
                    }));
        }
        return clearedByModel;
    }

    private void removeModel(final Car car) {
        car.setCarModel(null);
        if (car.getStatus() == Car.Status.ACTIVE || car.getStatus() == Car.Status.UNAVAILABLE) {
            car.setStatus(Car.Status.LACK_DOC);
        }
        car.setUpdatedAt(OffsetDateTime.now(clock));
    }

    @Override
    @Transactional
    public List<Car> markModelValidated(final long modelId) {
        final List<Car> cars = new ArrayList<>();
        carDao.findCarsByModelIds(List.of(modelId)).stream()
                .map(Car::getId)
                .sorted()
                .forEach(carId -> carDao.getCarByIdForUpdate(carId).ifPresent(cars::add));
        final OffsetDateTime now = OffsetDateTime.now(clock);
        cars.forEach(car -> car.setUpdatedAt(now));
        final List<Long> unavailable = cars.stream()
                .filter(car -> car.getStatus() == Car.Status.UNAVAILABLE)
                .map(Car::getId)
                .toList();
        if (!unavailable.isEmpty()) {
            republishAfterCommit(unavailable);
        }
        return cars;
    }

    /**
     * After the commit because it locks the owners, and one of them may hold their row while they wait for the model
     * this transaction has locked. A car that fails here is left for the sweep.
     */
    private void republishAfterCommit(final List<Long> carIds) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (final long carId : carIds) {
                    try {
                        carExhaustionRowProcessor.republishInNewTransaction(carId, Instant.now(clock));
                    } catch (final RuntimeException e) {
                        LOGGER.atError().setCause(e).addArgument(carId)
                                .log("Failed to republish the car id={} after its model was approved");
                    }
                }
            }
        });
    }

    private static String carLabel(final Car car) {
        final String brand = car.getBrand() != null ? car.getBrand() : "";
        final String model = car.getModel() != null ? car.getModel() : "";
        final String sep = !brand.isEmpty() && !model.isEmpty() ? " " : "";
        return brand + sep + model;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CarPriceMarketInsight> findActiveDayPriceMarketInsightByBrandAndModel(
            final String brand, final String model, final Long excludeCarId) {
        return carSearchDao.findActiveDayPriceMarketInsightByBrandAndModel(brand, model, excludeCarId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CarModelPriceSample> findActiveDayPricesForBrandModelPairs(
            final List<String> brands, final List<String> models) {
        return carSearchDao.findActiveDayPricesForBrandModelPairs(brands, models);
    }
}