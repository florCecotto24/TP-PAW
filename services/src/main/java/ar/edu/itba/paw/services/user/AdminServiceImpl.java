package ar.edu.itba.paw.services.user;


import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.admin.AdminCannotBlockGrantorException;
import ar.edu.itba.paw.exception.admin.AdminCannotUnblockRefundDebtorException;
import ar.edu.itba.paw.exception.admin.AdminCannotBlockSelfException;
import ar.edu.itba.paw.exception.admin.AdminPromoterNotAdminException;
import ar.edu.itba.paw.exception.admin.AdminCannotPauseAdminCarException;
import ar.edu.itba.paw.exception.admin.AdminCannotResumeOwnCarException;
import ar.edu.itba.paw.exception.car.CarBrandNotFoundException;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CatalogEntryValidatedException;
import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.UserDeletedException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarWithCover;
import ar.edu.itba.paw.models.dto.reservation.ReservationCard;
import ar.edu.itba.paw.models.dto.reservation.ReservationMessageDto;
import ar.edu.itba.paw.models.util.search.ReservationSearchCriteria;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.models.email.admin.AdminInvitationEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarPausedByAdminOwnerEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarRejectedByAdminOwnerEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarValidatedByAdminOwnerEmailPayload;

import ar.edu.itba.paw.services.car.CarBrandService;
import ar.edu.itba.paw.services.car.CarModelService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.email.EmailService;
import ar.edu.itba.paw.services.reservation.ReservationMessageService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.reservation.ReservationWorkflowService;
/**
 * Admin operations: user management, car moderation, catalog validation, and reservation inspection.
 *
 * This service is a pure orchestrator: it never talks to any DAO directly (project rule: a service may
 * only call its own DAO). All persistence access is delegated to the corresponding peer services
 * ({@link UserService}, {@link CarService}, {@link CarBrandService}, {@link CarModelService},
 * {@link ReservationService}, {@link ReservationMessageService}, {@link UserAccountDeletionService}).
 */
// Not final: webapp's @EnableMethodSecurity(proxyTargetClass = true) proxies via CGLIB subclassing.
@Service
public class AdminServiceImpl implements AdminService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AdminServiceImpl.class);

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int BOOTSTRAP_PASSWORD_LENGTH = 32;
    private static final char[] BOOTSTRAP_PASSWORD_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray();

    private final UserService userService;
    private final UserLocaleService userLocaleService;
    private final CarService carService;
    private final CarBrandService carBrandService;
    private final CarModelService carModelService;
    private final ReservationService reservationService;
    private final ReservationWorkflowService reservationWorkflowService;
    private final ReservationMessageService reservationMessageService;
    private final EmailService emailService;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetService passwordResetService;
    private final UserAccountDeletionService userAccountDeletionService;

    @Autowired
    public AdminServiceImpl(
            final UserService userService,
            final UserLocaleService userLocaleService,
            final CarService carService,
            final CarBrandService carBrandService,
            final CarModelService carModelService,
            final ReservationService reservationService,
            final ReservationWorkflowService reservationWorkflowService,
            final ReservationMessageService reservationMessageService,
            final EmailService emailService,
            final PasswordEncoder passwordEncoder,
            final PasswordResetService passwordResetService,
            final UserAccountDeletionService userAccountDeletionService) {
        this.userService = userService;
        this.userLocaleService = userLocaleService;
        this.carService = carService;
        this.carBrandService = carBrandService;
        this.carModelService = carModelService;
        this.reservationService = reservationService;
        this.reservationWorkflowService = reservationWorkflowService;
        this.reservationMessageService = reservationMessageService;
        this.emailService = emailService;
        this.passwordEncoder = passwordEncoder;
        this.passwordResetService = passwordResetService;
        this.userAccountDeletionService = userAccountDeletionService;
    }

    @Override
    @Transactional
    public void promoteUserToAdmin(final long targetUserId, final long assignedByUserId) {
        assertAdminCaller(assignedByUserId);
        userService.promoteToAdmin(targetUserId, assignedByUserId);
    }

    @Override
    @Transactional
    public void demoteUserFromAdmin(final long targetUserId, final long assignedByUserId) {
        assertAdminCaller(assignedByUserId);
        userService.demoteFromAdmin(targetUserId, assignedByUserId);
    }

    @Override
    @Transactional
    public User createAdminUser(
            final String email,
            final String forename,
            final String surname,
            final long assignedByUserId,
            final Locale locale) {
        assertAdminCaller(assignedByUserId);
        final String bootstrapPassword = randomBootstrapPassword();
        final User newUser = userService.createAdminUserWithEncodedPassword(
                email, forename, surname, passwordEncoder.encode(bootstrapPassword), assignedByUserId);
        passwordResetService.initiatePasswordReset(email, locale);
        emailService.sendAdminInvitation(
                AdminInvitationEmailPayload.builder()
                        .messageLocale(locale)
                        .recipientEmail(email)
                        .recipientFullName(forename + " " + surname)
                        .build());
        return newUser;
    }

    private static String randomBootstrapPassword() {
        final char[] buf = new char[BOOTSTRAP_PASSWORD_LENGTH];
        for (int i = 0; i < buf.length; i++) {
            buf[i] = BOOTSTRAP_PASSWORD_ALPHABET[SECURE_RANDOM.nextInt(BOOTSTRAP_PASSWORD_ALPHABET.length)];
        }
        return new String(buf);
    }

    @Override
    @Transactional
    public void blockUser(final long targetUserId, final long actingAdminId) {
        assertAdminCaller(actingAdminId);
        if (actingAdminId == targetUserId) {
            throw new AdminCannotBlockSelfException();
        }
        assertTargetIsNotOwnGrantor(targetUserId, actingAdminId);
        assertTargetNotDeleted(targetUserId);
        // Always ADMIN, also over a refund-overdue block: an admin block must not clear itself when the
        // owner later uploads the missing refund receipts.
        userService.blockUser(targetUserId, UserBlockReason.ADMIN);
    }

    @Override
    @Transactional
    public void unblockUser(final long targetUserId, final long actingAdminId) {
        assertAdminCaller(actingAdminId);
        // Same guards as blockUser: a blocked admin keeps its session, so it must not lift its own block.
        if (actingAdminId == targetUserId) {
            throw new AdminCannotBlockSelfException();
        }
        assertTargetNotDeleted(targetUserId);
        assertTargetIsNotOwnGrantor(targetUserId, actingAdminId);
        // Locks the owner before reading their refunds, as the sweep that blocks them does.
        userService.getUserByIdForUpdate(targetUserId);
        if (!reservationService.findOverdueRefundProofReservationIdsForOwner(targetUserId).isEmpty()) {
            throw new AdminCannotUnblockRefundDebtorException();
        }
        userService.unblockUser(targetUserId);
    }

    @Override
    @Transactional
    public void deleteUser(final long targetUserId, final long actingAdminId) {
        assertAdminCaller(actingAdminId);
        if (targetUserId == actingAdminId) {
            throw new AdminCannotBlockSelfException();
        }
        assertTargetIsNotOwnGrantor(targetUserId, actingAdminId);
        userAccountDeletionService.deleteAccount(targetUserId);
    }

    @Override
    @Transactional
    public void adminPauseCar(final long carId, final long actingAdminId) {
        assertAdminCaller(actingAdminId);
        final Car car = carService.getCarById(carId)
                .orElseThrow(() -> new CarNotFoundException(carId));
        if (car.getOwner().isAdmin()) {
            throw new AdminCannotPauseAdminCarException(carId);
        }
        if (!carService.markCarAsAdminPaused(carId)) {
            return;
        }
        reservationWorkflowService.cancelBlockingReservationsForAdminCarPause(carId);
        LOGGER.atInfo().addArgument(actingAdminId).addArgument(carId).log("Admin {} paused car {}");
        final User owner = car.getOwner();
        final String vehicleLabel = (car.getBrand() != null ? car.getBrand() : "")
                + (car.getBrand() != null && car.getModel() != null ? " " : "")
                + (car.getModel() != null ? car.getModel() : "");
        emailService.sendCarPausedByAdmin(
                CarPausedByAdminOwnerEmailPayload.builder()
                        .messageLocale(userLocaleService.resolveMailLocaleFor(owner))
                        .ownerEmail(owner.getEmail())
                        .ownerFullName(owner.getForename() + " " + owner.getSurname())
                        .vehicleLabel(vehicleLabel)
                        .carId(carId)
                        .build());
    }

    @Override
    @Transactional
    public void adminResumeCar(final long carId, final long actingAdminId) {
        assertAdminCaller(actingAdminId);
        final Car car = carService.getCarById(carId)
                .orElseThrow(() -> new CarNotFoundException(carId));
        if (car.getOwnerId() == actingAdminId) {
            throw new AdminCannotResumeOwnCarException(carId);
        }
        carService.releaseAdminCarPause(carId);
        LOGGER.atInfo().addArgument(actingAdminId).addArgument(carId).log("Admin {} resumed car {}");
    }

    @Override
    @Transactional
    public CarBrand validateCarBrand(final long brandId, final long actingAdminId) {
        assertAdminCaller(actingAdminId);
        lockBrand(brandId);
        return carBrandService.markAsValidated(brandId);
    }

    @Override
    @Transactional
    public void rejectCarBrand(final long brandId, final long actingAdminId) {
        assertAdminCaller(actingAdminId);
        final CarBrand brand = lockBrand(brandId);
        if (brand.isValidated()) {
            throw CatalogEntryValidatedException.brand();
        }
        LOGGER.atWarn().addArgument(brandId).addArgument(brand.getName()).log("Admin rejecting brand id={} name='{}'");
        final List<CarModel> models = new ArrayList<>();
        carModelService.findByBrandIdOrdered(brandId).stream()
                .map(CarModel::getId)
                .sorted()
                .forEach(modelId -> carModelService.findByIdForUpdate(modelId).ifPresent(models::add));
        rejectModels(brand, models, true);
    }

    @Override
    @Transactional
    public CarModel validateCatalogEntry(final long modelId, final long actingAdminId) {
        assertAdminCaller(actingAdminId);
        final CarModel model = lockModelAfterItsBrand(modelId);
        final CarBrand brand = model.getBrand();
        final boolean brandWillBeValidated = !brand.isValidated();
        final String brandName = brand.getName();
        final String modelName = model.getName();
        // Approving a pending model also validates its brand when that brand is still pending
        // (admin catalog: one click on the model should clear both pending rows).
        if (brandWillBeValidated) {
            brand.setValidated(true);
            carBrandService.markAsValidated(brand.getId());
        }
        if (model.isValidated()) {
            return model;
        }
        final List<Car> affectedCars = carService.markModelValidated(modelId);
        model.setValidated(true);
        carModelService.markAsValidated(modelId);
        for (final Car car : affectedCars) {
            final User owner = car.getOwner();
            final String vehicleLabel = brandName + " " + modelName;
            emailService.sendCarValidatedByAdmin(
                    CarValidatedByAdminOwnerEmailPayload.builder()
                            .messageLocale(userLocaleService.resolveMailLocaleFor(owner))
                            .ownerEmail(owner.getEmail())
                            .ownerFullName(owner.getForename() + " " + owner.getSurname())
                            .vehicleLabel(vehicleLabel)
                            .carId(car.getId())
                            .brandName(brandName)
                            .modelName(modelName)
                            .brandValidated(brandWillBeValidated)
                            .build());
        }
        return model;
    }

    @Override
    @Transactional
    public void rejectCatalogEntry(final long modelId, final long actingAdminId) {
        assertAdminCaller(actingAdminId);
        final CarModel model = lockModelAfterItsBrand(modelId);
        if (model.isValidated()) {
            throw CatalogEntryValidatedException.model();
        }
        final CarBrand brand = model.getBrand();
        final boolean isLastModelOfBrand = carModelService.countByBrandId(brand.getId()) == 1;
        rejectModels(brand, List.of(model), !brand.isValidated() && isLastModelOfBrand);
    }

    private CarBrand lockBrand(final long brandId) {
        return carBrandService.findByIdForUpdate(brandId)
                .orElseThrow(() -> new CarBrandNotFoundException(brandId));
    }

    /**
     * Every approval and rejection locks the brand, then its models by id, then their cars. It never locks an owner
     * after that: an owner who publishes a car, or chooses its model, holds their own row and waits for the model.
     */
    private CarModel lockModelAfterItsBrand(final long modelId) {
        carModelService.findById(modelId)
                .map(CarModel::getBrandId)
                .ifPresent(carBrandService::findByIdForUpdate);
        return carModelService.findByIdForUpdate(modelId)
                .orElseThrow(() -> new CarModelNotFoundException(modelId));
    }

    /**
     * Deletes the models, and the brand when it is rejected too, and mails the owner of each car once. A deactivated
     * car gets no mail: it cannot be given another model.
     */
    private void rejectModels(final CarBrand brand, final List<CarModel> models, final boolean brandRejected) {
        // Before the deletes: fk_cars_model_id has no ON DELETE SET NULL.
        final Map<Long, List<Car>> carsByModel =
                carService.clearCarModels(models.stream().map(CarModel::getId).collect(Collectors.toList()));
        final List<CarRejectedByAdminOwnerEmailPayload> mails = new ArrayList<>();
        for (final CarModel model : models) {
            carsByModel.getOrDefault(model.getId(), List.of()).stream()
                    .filter(car -> car.getStatus() != Car.Status.DEACTIVATED)
                    .forEach(car -> mails.add(rejectionMail(car, brand, model, brandRejected)));
            carModelService.deleteById(model.getId());
        }
        if (brandRejected) {
            carBrandService.deleteById(brand.getId());
        }
        mails.forEach(emailService::sendCarRejectedByAdmin);
    }

    private CarRejectedByAdminOwnerEmailPayload rejectionMail(
            final Car car, final CarBrand brand, final CarModel model, final boolean brandRejected) {
        final User owner = car.getOwner();
        return CarRejectedByAdminOwnerEmailPayload.builder()
                .messageLocale(userLocaleService.resolveMailLocaleFor(owner))
                .ownerEmail(owner.getEmail())
                .ownerFullName(owner.getForename() + " " + owner.getSurname())
                .vehicleLabel(brand.getName() + " " + model.getName())
                .carId(car.getId())
                .brandName(brand.getName())
                .modelName(model.getName())
                .brandRejected(brandRejected)
                .modelRejected(true)
                .carPaused(car.getStatus() == Car.Status.PAUSED || car.getStatus() == Car.Status.ADMIN_PAUSED)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<User> listUsers(
            final int page,
            final int pageSize,
            final Boolean blocked,
            final String role,
            final String query) {
        final UserRole roleFilter = parseAdminRoleFilter(role);
        return userService.findUsersPaginated(page, pageSize, blocked, roleFilter, query);
    }

    private static UserRole parseAdminRoleFilter(final String role) {
        if (role == null || role.isBlank()) {
            return null;
        }
        if ("admin".equalsIgnoreCase(role.trim())) {
            return UserRole.ADMIN;
        }
        if ("user".equalsIgnoreCase(role.trim())) {
            return UserRole.USER;
        }
        throw new IllegalArgumentException("Invalid role filter: " + role);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarWithCover> listCars(final Collection<Car.Status> statuses, final int page, final int pageSize) {
        return carService.findAllCarsPaginated(statuses, page, pageSize);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarCardWithMarket> listCarCards(
            final Collection<Car.Status> statuses, final int page, final int pageSize) {
        return carService.findAllCarCardsPaginated(statuses, page, pageSize);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ReservationCard> listAllReservations(final ReservationSearchCriteria criteria) {
        return reservationService.findAllReservationCards(criteria);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Reservation> getReservationById(final long reservationId) {
        return reservationService.getReservationById(reservationId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReservationMessageDto> getAdminChatMessages(
            final long reservationId, final int page, final int pageSize) {
        return reservationMessageService.getAdminChatMessages(reservationId, page, pageSize);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReservationMessageDto> getChatMessagesAfter(
            final long reservationId, final long afterMessageId, final int limit) {
        return reservationMessageService.findMessagesAfter(reservationId, afterMessageId, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public long countReservationMessages(final long reservationId) {
        return reservationMessageService.countMessages(reservationId);
    }

    /**
     * An admin may not block or delete the admin who granted them their role. The guard reads the
     * ACTING admin's grantor: the admins they promoted themselves remain moderatable.
     */
    private void assertTargetIsNotOwnGrantor(final long targetUserId, final long actingAdminId) {
        userService.getUserById(targetUserId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        final User actingAdmin = userService.getUserById(actingAdminId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        actingAdmin.getRoleAssignedBy().ifPresent(grantorId -> {
            if (grantorId == targetUserId) {
                throw new AdminCannotBlockGrantorException();
            }
        });
    }

    /**
     * A deleted account can no longer be blocked or unblocked. An unknown id passes: blocking it stays the
     * no-op it was before.
     */
    private void assertTargetNotDeleted(final long targetUserId) {
        if (userService.getUserById(targetUserId).filter(User::isDeleted).isPresent()) {
            throw new UserDeletedException();
        }
    }

    private void assertAdminCaller(final long actingAdminId) {
        if (!userService.findRolesForUser(actingAdminId).contains(UserRole.ADMIN)) {
            throw new AdminPromoterNotAdminException();
        }
    }

}
