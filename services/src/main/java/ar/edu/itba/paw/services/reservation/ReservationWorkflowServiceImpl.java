package ar.edu.itba.paw.services.reservation;

import static ar.edu.itba.paw.util.ReservationServiceSupport.isBlank;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException;
import ar.edu.itba.paw.exception.reservation.ReservationCancelNotAllowedException;
import ar.edu.itba.paw.exception.reservation.ReservationConflictException;
import ar.edu.itba.paw.exception.reservation.RiderReservationException;
import ar.edu.itba.paw.exception.user.UserDeletedException;
import ar.edu.itba.paw.exception.reservation.ReservationNotFoundException;
import ar.edu.itba.paw.models.domain.car.AvailabilityPeriod;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.util.time.WallDateTimeParsing;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.reservation.ReservationParticipantRole;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.services.reservation.ReservationPricingService.ReservationPlan;
import ar.edu.itba.paw.util.ReservationMailComposer;

import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.user.UserReadinessService;
import ar.edu.itba.paw.services.user.UserService;
/**
 * Mutating reservation lifecycle: rider submissions, rider-driven period edits, participant
 * cancellations, the system-driven cancellation used by the payment-proof expiration job,
 * and the owner "car returned" toggle. All validation and pricing math is delegated to
 * {@link ReservationPricingService}; emails to
 * {@link ReservationMailComposer}; the refund-obligation email that follows a confirmed
 * cancellation to {@link ReservationPaymentService}. Rows are read and written through
 * {@link ReservationService}, the only owner of {@code ReservationDao}.
 */
@Service
public class ReservationWorkflowServiceImpl implements ReservationWorkflowService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReservationWorkflowServiceImpl.class);

    private static final int MAX_YEAR = 9999;

    private final ReservationService reservationService;
    private final ReservationAvailabilityService reservationAvailabilityService;
    private final ReservationPricingService pricingService;
    private final UserService userService;
    private final UserReadinessService userReadinessService;
    private final CarService carService;
    private final ReservationMailComposer mailComposer;
    private final ReservationPaymentService reservationPaymentService;
    private final ReservationBookingChecks bookingChecks;
    private final Clock clock;

    @Autowired
    public ReservationWorkflowServiceImpl(
            @Lazy final ReservationService reservationService,
            final ReservationAvailabilityService reservationAvailabilityService,
            final ReservationPricingService pricingService,
            final UserService userService,
            final UserReadinessService userReadinessService,
            final CarService carService,
            final ReservationMailComposer mailComposer,
            @Lazy final ReservationPaymentService reservationPaymentService,
            final Clock clock) {
        this.reservationService = reservationService;
        this.reservationAvailabilityService = reservationAvailabilityService;
        this.pricingService = pricingService;
        this.userService = userService;
        this.userReadinessService = userReadinessService;
        this.carService = carService;
        this.mailComposer = mailComposer;
        this.reservationPaymentService = reservationPaymentService;
        this.clock = clock;
        this.bookingChecks = new ReservationBookingChecks(userService, carService);
    }

    // ---------------------------------------------------------------------------------------
    // Submit + edit
    // ---------------------------------------------------------------------------------------

    @Override
    @Transactional
    public Reservation submitRiderReservationByCar(
            final long riderId,
            final long carId,
            final Long availabilityId,
            final String fromDateTime,
            final String untilDateTime) {
        // The car comes from the request body, so a car that does not exist is a bad request, not a missing resource.
        final Car car = carService.getCarById(carId)
                .orElseThrow(() -> new RiderReservationException(MessageKeys.RESERVATION_RIDER_LISTING_NOT_FOUND));
        // Defense in depth: the catalog already hides blocked-owner cars, but a direct POST should also fail.
        if (car.getOwner() != null && car.getOwner().isBlocked()) {
            throw ReservationAccessDeniedException.withCode(MessageKeys.RESERVATION_OWNER_BLOCKED);
        }
        // Only ACTIVE cars with an approved model are bookable. Paused / admin-paused / lack-doc / unavailable /
        // deactivated cars may still expose OFFERED availability rows, but a direct POST must be rejected regardless.
        requireBookableCar(car);
        final User rider = userService.getUserById(riderId)
                .orElseThrow(() -> new ReservationNotFoundException(MessageKeys.RESERVATION_RIDER_USER_NOT_FOUND));
        // A deleted account can no longer sign in, but a request authenticated just before its deletion
        // committed still gets here. This check rejects it early; the booking checks close the race under lock.
        if (rider.isDeleted()) {
            throw new UserDeletedException();
        }
        // Blocked riders may still authenticate (e.g. to finish in-progress trips) but must not
        // create new reservations. Existing reservations are left alone.
        if (rider.isBlocked()) {
            throw ReservationAccessDeniedException.withCode(MessageKeys.RESERVATION_RIDER_BLOCKED);
        }
        final OffsetDateTime[] interval = parseAndOrderInterval(
                fromDateTime, untilDateTime,
                AvailabilityPeriod::parseWallLocalDateTimeToUtc, AvailabilityPeriod::parseWallLocalDateTimeToUtc);
        final OffsetDateTime startDate = interval[0];
        final OffsetDateTime endDate = interval[1];
        pricingService.validateRiderReservationPricingInterval(
                carId, availabilityId, startDate, endDate, car.getMinimumRentalDays());
        if (car.getOwner().getId() == rider.getId()) {
            throw ReservationAccessDeniedException.withCode(MessageKeys.RESERVATION_RIDER_CANNOT_RESERVE_OWN_LISTING);
        }
        if (!userReadinessService.hasUploadedLicenseAndIdentity(rider)) {
            throw ReservationAccessDeniedException.withCode(MessageKeys.RESERVATION_RIDER_DOCUMENTATION_REQUIRED);
        }
        // Read from the owner already loaded: a lookup through UserService would throw inside this
        // transaction and mark it rollback-only.
        final String cbu = car.getOwner().getCbu()
                .filter(value -> !value.isBlank())
                .orElseThrow(() -> {
                    LOGGER.atWarn().addArgument(car.getOwner().getId())
                            .log("Owner payment details unavailable for ownerId={}");
                    return new ReservationConflictException(MessageKeys.RESERVATION_OWNER_PAYMENT_DETAILS_UNAVAILABLE);
                });
        final OffsetDateTime proofDeadline = OffsetDateTime.ofInstant(
                clock.instant().plus(pricingService.getConfiguredPaymentProofDeadlineHours(), ChronoUnit.HOURS),
                ZoneOffset.UTC);
        return createReservationForCar(
                rider.getId(), carId, startDate, endDate,
                Reservation.Status.PENDING, proofDeadline, cbu);
    }

    @Override
    @Transactional
    public Reservation editPendingReservationByRider(
            final long riderId,
            final long reservationId,
            final String fromDateTime,
            final String untilDateTime) {
        // The security rule of PATCH only asks to see the reservation, so who may edit it and in which state
        // is decided here. Only the rider changes the dates: the owner asking for it may not, whatever the state.
        final Reservation reservation = reservationService.getRiderReservationById(riderId, reservationId)
                .orElseThrow(() -> ReservationAccessDeniedException.withCode(MessageKeys.RESERVATION_EDIT_NOT_ALLOWED));
        if (reservation.getStatus() != Reservation.Status.PENDING
                || reservation.getPaymentReceiptFileId().isPresent()) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_EDIT_NOT_ALLOWED);
        }
        // An unpaid hold past its deadline is about to be cancelled by the scheduler; editing must not revive it.
        if (reservation.getPaymentProofDeadlineAt()
                .map(OffsetDateTime.now(clock)::isAfter)
                .orElse(false)) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_PAYMENT_PROOF_DEADLINE_PASSED);
        }
        final long carId = reservation.getCarId();
        final OffsetDateTime[] interval = parseAndOrderInterval(
                fromDateTime, untilDateTime,
                value -> parseDayOrDateTime(value, day -> pricingService.pickupAt(carId, day)),
                value -> parseDayOrDateTime(value, day -> pricingService.returnAt(carId, day)));
        final OffsetDateTime startDate = interval[0];
        final OffsetDateTime endDate = interval[1];
        final Car car = carService.getCarById(carId)
                .orElseThrow(() -> new ReservationNotFoundException(MessageKeys.RESERVATION_RIDER_LISTING_NOT_FOUND));
        // Moving or extending the reservation window re-introduces bookability, so a car that
        // became non-ACTIVE after the reservation was created can no longer be edited.
        requireBookableCar(car);
        pricingService.validateRiderReservationPricingInterval(
                carId, null, startDate, endDate, car.getMinimumRentalDays());
        carService.lockForReservationWrite(carId);
        // Re-check under the booking lock (TOCTOU vs pause / exhaustion / LACK_DOC).
        final Car lockedCar = carService.getCarById(carId)
                .orElseThrow(() -> new ReservationNotFoundException(MessageKeys.RESERVATION_RIDER_LISTING_NOT_FOUND));
        requireBookableCar(lockedCar);
        requireParticipantsNotBlocked(lockedCar.getOwnerId(), riderId);
        if (reservationService.hasActiveOverlapByCarExcluding(carId, startDate, endDate, reservationId)) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_CONFLICT_OVERLAP);
        }
        final LocalDate firstBillableDay = startDate.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalDate();
        final LocalDate lastBillableDay = endDate.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalDate();
        final ReservationPlan plan = pricingService.planReservationByCar(carId, firstBillableDay, lastBillableDay)
                .filter(p -> p.total().signum() > 0)
                .orElseThrow(() -> new RiderReservationException(MessageKeys.RESERVATION_TOTAL_PRICE_INVALID));

        // The payment-proof deadline is not reset: re-editing must not hold the car indefinitely without paying.
        final int updated = reservationService.updateRiderPendingReservationPeriod(
                reservationId, riderId, startDate, endDate, plan.total());
        if (updated == 0) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_EDIT_NOT_ALLOWED);
        }
        // Replace the covering availability bridge so subsequent reads of the per-day plan reflect the
        // freshly chosen window (the rider may have moved the period onto different availability rows).
        reservationAvailabilityService.deleteCoveringAvailabilities(reservationId);
        reservationAvailabilityService.insertCoveringAvailabilities(reservationId, plan.coveringAvailabilityIds());

        final Reservation refreshed = reservationService.getRiderReservationById(riderId, reservationId).orElse(reservation);
        mailComposer.sendReservationEditedEmail(refreshed, plan.firstDayAvailability());
        LOGGER.atInfo()
                .addArgument(reservationId).addArgument(riderId)
                .addArgument(startDate).addArgument(endDate)
                .log("Rider riderId={} edited reservation id={} new period [{} -> {}]");
        return refreshed;
    }

    /**
     * Shared input pre-check for submit and edit: rejects blank inputs, unparseable wall-time
     * strings, and end-before-start ordering. Returns the parsed UTC instants.
     */
    private static OffsetDateTime[] parseAndOrderInterval(
            final String fromDateTime,
            final String untilDateTime,
            final Function<String, OffsetDateTime> parseFrom,
            final Function<String, OffsetDateTime> parseUntil) {
        if (isBlank(fromDateTime) || isBlank(untilDateTime)) {
            throw new RiderReservationException(MessageKeys.RESERVATION_RIDER_DATES_REQUIRED);
        }
        final OffsetDateTime startDate;
        final OffsetDateTime endDate;
        try {
            startDate = parseFrom.apply(fromDateTime);
            endDate = parseUntil.apply(untilDateTime);
        } catch (final DateTimeException e) {
            throw RiderReservationException.wrapping(e, MessageKeys.RESERVATION_RIDER_DATES_INVALID_FORMAT);
        }
        requireSupportedYear(startDate.getYear());
        requireSupportedYear(endDate.getYear());
        if (!endDate.isAfter(startDate)) {
            throw new RiderReservationException(MessageKeys.RESERVATION_RIDER_END_NOT_AFTER_START);
        }
        return new OffsetDateTime[] {startDate, endDate};
    }

    /** ISO dates admit a signed year of nine digits, which the database cannot compare with. */
    private static void requireSupportedYear(final int year) {
        if (year < 1 || year > MAX_YEAR) {
            throw new RiderReservationException(MessageKeys.RESERVATION_RIDER_DATES_INVALID_FORMAT);
        }
    }

    /** A wall date-time as it is, or a day ({@code yyyy-MM-dd}) at the time {@code atHandover} gives it. */
    private static OffsetDateTime parseDayOrDateTime(
            final String value, final Function<LocalDate, OffsetDateTime> atHandover) {
        if (value.indexOf('T') >= 0) {
            return AvailabilityPeriod.parseWallLocalDateTimeToUtc(value);
        }
        final LocalDate day = LocalDate.parse(value.trim());
        // Checked before the handover time, which is looked up in the database by this day.
        requireSupportedYear(day.getYear());
        return atHandover.apply(day);
    }

    private Reservation createReservationForCar(
            final long riderId,
            final long carId,
            final OffsetDateTime startDate,
            final OffsetDateTime endDate,
            final Reservation.Status status,
            final OffsetDateTime paymentProofDeadlineAt,
            final String ownerCbu) {
        // Re-check under the booking lock (TOCTOU vs pause / exhaustion / LACK_DOC / blocks).
        final Car lockedCar = bookingChecks.lockBookable(riderId, carId);
        if (reservationService.hasActiveOverlapByCar(carId, startDate, endDate)) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_CONFLICT_OVERLAP);
        }
        final LocalDate firstBillableDay = startDate.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalDate();
        final LocalDate lastBillableDay = endDate.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalDate();
        final ReservationPlan plan = pricingService.planReservationByCar(carId, firstBillableDay, lastBillableDay)
                .filter(p -> p.total().signum() > 0)
                .orElseThrow(() -> new RiderReservationException(MessageKeys.RESERVATION_TOTAL_PRICE_INVALID));
        final Reservation reservation = reservationService.createReservationForCar(
                riderId, carId, startDate, endDate, status, plan.total(), paymentProofDeadlineAt);
        reservationAvailabilityService.insertCoveringAvailabilities(reservation.getId(), plan.coveringAvailabilityIds());
        mailComposer.sendReservationCreatedEmail(riderId, carId, reservation, lockedCar, plan.firstDayAvailability(), ownerCbu);
        LOGGER.atInfo()
                .addArgument(reservation.getId()).addArgument(carId).addArgument(riderId).addArgument(status)
                .log("Created car-based reservation id={} carId={} riderId={} status={}");
        return reservation;
    }

    /**
     * Called under the car's booking lock. Blocking a user does not touch the car row, so that lock does not
     * cover it: both flags are read again from the database (the owner and rider entities were loaded before).
     */
    private void requireParticipantsNotBlocked(final long ownerId, final long riderId) {
        requireOwnerNotBlocked(ownerId);
        if (userService.isBlocked(riderId)) {
            throw ReservationAccessDeniedException.withCode(MessageKeys.RESERVATION_RIDER_BLOCKED);
        }
    }

    private void requireOwnerNotBlocked(final long ownerId) {
        if (userService.isBlocked(ownerId)) {
            throw ReservationAccessDeniedException.withCode(MessageKeys.RESERVATION_OWNER_BLOCKED);
        }
    }

    // ---------------------------------------------------------------------------------------
    // Cancellations
    // ---------------------------------------------------------------------------------------

    @Override
    @Transactional
    public void cancelBlockingReservationsForAdminCarPause(final long carId) {
        final OffsetDateTime nowUtc = OffsetDateTime.now(clock);
        // One query for the rows and their mail data, one for their pickup places; a STARTED
        // reservation is not among them: the car is already with the rider.
        final List<Reservation> reservations = reservationService.findReservationsCancelledByAdminPause(carId);
        final Map<Long, CarAvailability> pickups = reservationAvailabilityService
                .findEffectivePickupAvailabilitiesForReservations(
                        reservations.stream().map(Reservation::getId).toList());
        for (final Reservation reservation : reservations) {
            cancelForAdminPause(reservation, pickups.get(reservation.getId()), nowUtc);
        }
    }

    private void cancelForAdminPause(
            final Reservation reservation, final CarAvailability pickup, final OffsetDateTime nowUtc) {
        final long reservationId = reservation.getId();
        if (reservationService.applyAdminCarPauseCancellation(reservationId, refundDeadlineIfPaid(nowUtc)) == 0) {
            return;
        }
        // The locked write refreshed this same managed row, so it carries the state it stored.
        sendCancellationEmails(reservation, pickup);
        LOGGER.atInfo().addArgument(reservationId).log("Admin car pause cancelled reservation id={}");
    }

    /** Candidate refund-proof deadline; the locked write keeps it only if the rider had paid. */
    private OffsetDateTime refundDeadlineIfPaid(final OffsetDateTime nowUtc) {
        return nowUtc.plusHours(pricingService.getConfiguredRefundProofDeadlineHours());
    }

    /**
     * Cancellation emails decided by the state the locked write stored, not by the copy loaded before it:
     * a payment accepted in between must still trigger the owner's refund obligation.
     */
    private void sendCancellationEmails(final Reservation cancelled) {
        sendCancellationEmails(cancelled, reservationAvailabilityService
                .findEffectivePickupAvailabilityForReservation(cancelled.getId()).orElse(null));
    }

    private void sendCancellationEmails(final Reservation cancelled, final CarAvailability pickup) {
        final boolean refundRequired = cancelled.isPaymentRefundRequired();
        mailComposer.sendCancellationEmail(cancelled, pickup, !refundRequired);
        if (refundRequired) {
            reservationPaymentService.sendOwnerRefundProofObligationEmail(cancelled, false);
        }
    }

    @Override
    @Transactional
    public Optional<Reservation> cancelReservationAsParticipant(final long userId, final long reservationId) {
        final Optional<Reservation> opt = reservationService.getReservationById(reservationId);
        if (opt.isEmpty()) {
            return Optional.empty();
        }
        final Reservation r = opt.get();
        final boolean isRider = r.getRiderId() == userId;
        final boolean isOwner = Optional.ofNullable(r.getCar())
                .map(c -> c.getOwner().getId() == userId)
                .orElse(false);
        if (!isRider && !isOwner) {
            return Optional.empty();
        }
        final Reservation.Status cancelledStatus =
                isRider ? Reservation.Status.CANCELLED_BY_RIDER : Reservation.Status.CANCELLED_BY_OWNER;
        final OffsetDateTime nowUtc = OffsetDateTime.now(clock);
        // Fast rejection on the loaded copy; the DAO checks again on the locked, re-read row.
        final boolean cancellable = switch (r.getStatus()) {
            case PENDING -> r.getPaymentReceiptFileId().isEmpty();
            case ACCEPTED -> nowUtc.isBefore(r.getStartDate());
            default -> false;
        };
        if (!cancellable) {
            return Optional.empty();
        }
        final int updated = reservationService.updateParticipantCancellationWithRefundMeta(
                reservationId, cancelledStatus, refundDeadlineIfPaid(nowUtc));
        if (updated == 0) {
            return Optional.empty();
        }
        final Optional<Reservation> cancelled = reservationService.getReservationById(reservationId);
        cancelled.ifPresent(res -> {
            sendCancellationEmails(res);
            LOGGER.atInfo().addArgument(userId).addArgument(reservationId).addArgument(cancelledStatus)
                    .log("Participant userId={} cancelled reservation id={} ({})");
        });
        return cancelled;
    }

    @Override
    @Transactional
    public Reservation cancelReservationAsParticipantScoped(
            final long viewerUserId, final long reservationId, final ReservationParticipantRole viewerRole) {
        final Optional<Reservation> reservationOpt = viewerRole == null
                ? Optional.empty()
                : switch (viewerRole) {
                    case RIDER -> reservationService.getRiderReservationById(viewerUserId, reservationId);
                    case OWNER -> reservationService.getOwnerReservationById(viewerUserId, reservationId);
                };
        if (reservationOpt.isEmpty()) {
            throw ReservationAccessDeniedException.denied();
        }
        return cancelReservationAsParticipant(viewerUserId, reservationId)
                .orElseThrow(ReservationCancelNotAllowedException::notAllowed);
    }

    @Override
    @Transactional
    public Reservation patchReservation(
            final long viewerUserId,
            final long reservationId,
            final Reservation.Status status,
            final Boolean carReturned,
            final String fromDateTimeWall,
            final String untilDateTimeWall) {
        if (reservationService.getReservationById(reservationId).isEmpty()) {
            throw new ReservationNotFoundException(MessageKeys.RESERVATION_NOT_FOUND);
        }
        if (status == Reservation.Status.ACCEPTED) {
            if (reservationService.getRiderReservationById(viewerUserId, reservationId).isEmpty()) {
                throw ReservationAccessDeniedException.denied();
            }
            reservationPaymentService.acceptWithPaymentReceipt(viewerUserId, reservationId);
        } else if (status != null) {
            final ReservationParticipantRole role = switch (status) {
                case CANCELLED_BY_RIDER -> ReservationParticipantRole.RIDER;
                case CANCELLED_BY_OWNER -> ReservationParticipantRole.OWNER;
                default -> throw ReservationCancelNotAllowedException.notAllowed();
            };
            cancelReservationAsParticipantScoped(viewerUserId, reservationId, role);
        }
        if (Boolean.TRUE.equals(carReturned)) {
            markCarReturnedByOwner(viewerUserId, reservationId);
        }
        if (fromDateTimeWall != null || untilDateTimeWall != null) {
            final Reservation existing = reservationService.getReservationById(reservationId)
                    .orElseThrow(ReservationAccessDeniedException::denied);
            final String from = fromDateTimeWall != null
                    ? fromDateTimeWall
                    : WallDateTimeParsing.formatUtcAsClientWallDateTimeInput(existing.getStartDate());
            final String until = untilDateTimeWall != null
                    ? untilDateTimeWall
                    : WallDateTimeParsing.formatUtcAsClientWallDateTimeInput(existing.getEndDate());
            editPendingReservationByRider(viewerUserId, reservationId, from, until);
        }
        return reservationService.getReservationById(reservationId)
                .orElseThrow(ReservationAccessDeniedException::denied);
    }

    // ---------------------------------------------------------------------------------------
    // Mark car returned
    // ---------------------------------------------------------------------------------------

    @Override
    @Transactional
    public void markCarReturnedByOwner(final long ownerUserId, final long reservationId) {
        // Only the owner marks the return: the rider asking for it may not, whatever the state.
        final Reservation r = reservationService.getOwnerReservationById(ownerUserId, reservationId)
                .orElseThrow(() -> ReservationAccessDeniedException.withCode(
                        MessageKeys.RESERVATION_MARK_RETURNED_NOT_ALLOWED));
        if (!OffsetDateTime.now(clock).isAfter(r.getEndDate())) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_MARK_RETURNED_NOT_ALLOWED);
        }
        // ACCEPTED/STARTED follow the normal flow; FINISHED without carReturned lets the owner
        // unblock their review (review submission requires carReturned).
        if (r.getStatus() != Reservation.Status.ACCEPTED
                && r.getStatus() != Reservation.Status.STARTED
                && r.getStatus() != Reservation.Status.FINISHED) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_MARK_RETURNED_NOT_ALLOWED);
        }
        if (r.isCarReturned()) {
            return;
        }
        final int updated = reservationService.markCarReturned(reservationId, ownerUserId);
        if (updated == 0) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_MARK_RETURNED_NOT_ALLOWED);
        }
        syncFinishedStatusWithCarReturned(ownerUserId, reservationId);
        LOGGER.atInfo().addArgument(ownerUserId).addArgument(reservationId)
                .log("Owner ownerUserId={} marked car returned for reservation id={}");
    }

    /** Sets {@link Reservation.Status#FINISHED} once the car is marked returned; a return is never unmarked. */
    private void syncFinishedStatusWithCarReturned(final long ownerUserId, final long reservationId) {
        final Optional<Reservation> freshOpt = reservationService.getOwnerReservationById(ownerUserId, reservationId);
        if (freshOpt.isEmpty()) {
            return;
        }
        final Reservation fresh = freshOpt.get();
        final boolean carReturned = fresh.isCarReturned();
        if (carReturned
                && (fresh.getStatus() == Reservation.Status.ACCEPTED
                        || fresh.getStatus() == Reservation.Status.STARTED)) {
            reservationService.updateReservationStatus(reservationId, Reservation.Status.FINISHED);
        }
    }

    /** A car takes a new booking, or new dates, only while it is ACTIVE and its catalog model is approved. */
    private static void requireBookableCar(final Car car) {
        if (car.getStatus() != Car.Status.ACTIVE || car.isModelPendingValidation()) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_CAR_NOT_ACTIVE);
        }
    }
}
