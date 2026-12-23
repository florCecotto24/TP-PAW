package ar.edu.itba.paw.services.car;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.dto.GalleryMediaUpload;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.persistence.car.CarDao;
import ar.edu.itba.paw.services.email.EmailService;
import ar.edu.itba.paw.services.file.StoredFileService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.services.user.UserLocaleService;
import ar.edu.itba.paw.services.user.UserService;

/** The service with its mocks, and the cars that its tests share. */
@ExtendWith(MockitoExtension.class)
abstract class CarServiceImplTestSupport {

    static final byte[] PDF = {0x25, 0x50, 0x44, 0x46, 0x2d};

    /** After every fixture car, which was last changed when the test built it. */
    static final Instant NOW = Instant.parse("2040-01-01T12:00:00Z");

    static final List<GalleryMediaUpload> PHOTOS =
            List.of(new GalleryMediaUpload("photo.png", "image/png", new byte[] {1}));

    @Mock
    CarDao carDao;

    @Mock
    UserService userService;

    @Mock
    UserLocaleService userLocaleService;

    @Mock
    CarAvailabilityService carAvailabilityService;

    @Mock
    EmailService emailService;

    @Mock
    StoredFileService storedFileService;

    @Mock
    AdminService adminService;

    @Mock
    CarListingPolicyService carListingPolicyService;

    @Mock
    CarMarketInsightService carMarketInsightService;

    @Mock
    CarGalleryMediaService carGalleryMediaService;

    @Mock
    CarExhaustionRowProcessor carExhaustionRowProcessor;

    @Mock
    ReservationService reservationService;

    @Mock
    CarModelService carModelService;

    @Mock
    CarPictureService carPictureService;

    CarServiceImpl carService;

    @BeforeEach
    void setUp() {
        carService = serviceOver(carDao, userService, storedFileService);
    }

    final CarServiceImpl serviceOver(
            final CarDao cars, final UserService users, final StoredFileService storedFiles) {
        return new CarServiceImpl(
                cars, users, userLocaleService, carAvailabilityService, emailService, storedFiles,
                adminService, carListingPolicyService, carMarketInsightService, carGalleryMediaService,
                carExhaustionRowProcessor, reservationService, carModelService, carPictureService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    static Car ownedCar(final long carId, final long ownerId) {
        return Car.builder()
                .id(carId)
                .owner(User.identities(ownerId, "owner@test.com", "Owner", "Test"))
                .plate("DEA001")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
    }

    static Car carWithInsurance(final long storedFileId, final Car.Status status) {
        final Car car = activeCarOwnedBy(2L);
        car.setStatus(status);
        car.setInsuranceFile(storedFile(storedFileId));
        return car;
    }

    static StoredFile storedFile(final long id) {
        return StoredFile.identified(
                id, User.identities(2L, "o@test.com", "O", "O"), "policy.pdf", "application/pdf", PDF, null);
    }

    static Car carLastChangedIn2020(final long ownerId) {
        return Car.builder()
                .id(1L)
                .owner(User.identities(ownerId, "o@test.com", "O", "O"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.ACTIVE)
                .description("Original")
                .updatedAt(OffsetDateTime.parse("2020-01-01T10:00:00Z"))
                .build();
    }

    static Car activeCarOwnedBy(final long ownerId) {
        return Car.builder()
                .id(1L)
                .owner(User.identities(ownerId, "o@test.com", "O", "O"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.ACTIVE)
                .description("Original")
                .build();
    }
}
