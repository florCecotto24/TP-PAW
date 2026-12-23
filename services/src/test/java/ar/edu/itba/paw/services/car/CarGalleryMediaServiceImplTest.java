package ar.edu.itba.paw.services.car;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.AdditionalAnswers;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.dto.GalleryMediaUpload;
import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarPicture;
import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.policy.CarGalleryUploadPolicy;
import ar.edu.itba.paw.services.file.ImageService;
import ar.edu.itba.paw.services.file.StoredFileService;

@ExtendWith(MockitoExtension.class)
class CarGalleryMediaServiceImplTest {

    private static final long OWNER_ID = 5L;
    private static final long CAR_ID = 42L;
    private static final long IMAGE_ID = 9L;
    private static final long VIDEO_ID = 11L;
    private static final byte[] PNG = {1, 2, 3};
    private static final byte[] MP4 = {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm'};

    @Mock
    private ImageService imageService;
    @Mock
    private StoredFileService storedFileService;
    @Mock
    private CarPictureService carPictureService;
    @Mock
    private CarService carService;
    @Mock
    private CarGalleryUploadPolicy carGalleryUploadPolicy;

    private CarGalleryMediaServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new CarGalleryMediaServiceImpl(
                imageService, storedFileService, carPictureService, carService, carGalleryUploadPolicy);
    }

    private void givenAnOwnedCar() {
        final Car car = Car.builder()
                .id(CAR_ID)
                .owner(User.identities(OWNER_ID, "o@test.com", "O", "O"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(car));
    }

    private void givenAGalleryOfUpToEightItems() {
        Mockito.when(carGalleryUploadPolicy.getMaxItems()).thenReturn(8);
    }

    private void givenThePngIsStored() {
        Mockito.when(imageService.createImage("car.png", "image/png", PNG))
                .thenReturn(Image.identified(IMAGE_ID, "car.png", "image/png", PNG));
    }

    @Test
    void testAppendGalleryMediaPlacesThePictureAfterTheLastOne() {
        // 1. Arrange — the gallery already has pictures up to order 3.
        givenAnOwnedCar();
        givenAGalleryOfUpToEightItems();
        givenThePngIsStored();
        final CarPicture expected = Mockito.mock(CarPicture.class);
        Mockito.when(carPictureService.findMaxDisplayOrderByCarId(CAR_ID)).thenReturn(3);
        Mockito.when(carPictureService.createCarPicture(CAR_ID, IMAGE_ID, 4)).thenReturn(expected);

        // 2. Act
        final CarPicture created = service.appendGalleryMedia(
                OWNER_ID, CAR_ID, new GalleryMediaUpload("car.png", "image/png", PNG));

        // 3. Assert
        Assertions.assertSame(expected, created);
    }

    @Test
    void testAppendGalleryMediaStartsAtOneOnAnEmptyGallery() {
        // 1. Arrange — no pictures yet (the service answers 0 for an empty gallery).
        givenAnOwnedCar();
        givenAGalleryOfUpToEightItems();
        givenThePngIsStored();
        final CarPicture expected = Mockito.mock(CarPicture.class);
        Mockito.when(carPictureService.findMaxDisplayOrderByCarId(CAR_ID)).thenReturn(0);
        Mockito.when(carPictureService.createCarPicture(CAR_ID, IMAGE_ID, 1)).thenReturn(expected);

        // 2. Act
        final CarPicture created = service.appendGalleryMedia(
                OWNER_ID, CAR_ID, new GalleryMediaUpload("car.png", "image/png", PNG));

        // 3. Assert
        Assertions.assertSame(expected, created);
    }

    @Test
    void testAppendGalleryMediaFillsTheLastPlaceOfTheGallery() {
        // 1. Arrange
        givenAnOwnedCar();
        givenAGalleryOfUpToEightItems();
        givenThePngIsStored();
        final CarPicture expected = Mockito.mock(CarPicture.class);
        Mockito.when(carPictureService.countByCarId(CAR_ID)).thenReturn(7L);
        Mockito.when(carPictureService.findMaxDisplayOrderByCarId(CAR_ID)).thenReturn(7);
        Mockito.when(carPictureService.createCarPicture(CAR_ID, IMAGE_ID, 8)).thenReturn(expected);

        // 2. Act
        final CarPicture created = service.appendGalleryMedia(
                OWNER_ID, CAR_ID, new GalleryMediaUpload("car.png", "image/png", PNG));

        // 3. Assert
        Assertions.assertSame(expected, created);
    }

    @Test
    void testAppendGalleryMediaCountsTheGalleryUnderTheLock() {
        // 1. Arrange — another upload took the last place before this one got the lock
        givenAnOwnedCar();
        givenAGalleryOfUpToEightItems();
        final GalleryFilledDuringTheWait gallery = new GalleryFilledDuringTheWait();
        service = new CarGalleryMediaServiceImpl(
                imageService, storedFileService,
                Mockito.mock(CarPictureService.class, AdditionalAnswers.delegatesTo(gallery)),
                Mockito.mock(CarService.class, AdditionalAnswers.delegatesTo(gallery)),
                carGalleryUploadPolicy);
        final GalleryMediaUpload photo = new GalleryMediaUpload("car.png", "image/png", PNG);

        // 2. Act
        final CarValidationException thrown = Assertions.assertThrows(
                CarValidationException.class, () -> service.appendGalleryMedia(OWNER_ID, CAR_ID, photo));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_GALLERY_TOO_MANY_ITEMS, thrown.getMessageCode());
    }

    @Test
    void testAppendGalleryMediaStoresTheVideoWithTheTypeReadFromItsBytes() {
        // 1. Arrange — the browser did not know the type of the file and sent a generic one.
        givenAnOwnedCar();
        givenAGalleryOfUpToEightItems();
        final StoredFile video = StoredFile.identified(VIDEO_ID, User.identities(OWNER_ID, "o@test.com", "O", "O"),
                "clip.mov", "video/mp4", MP4, OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC));
        final CarPicture expected = Mockito.mock(CarPicture.class);
        Mockito.when(storedFileService.create(OWNER_ID, "clip.mov", "video/mp4", MP4)).thenReturn(video);
        Mockito.when(carPictureService.createCarPictureFromVideo(CAR_ID, VIDEO_ID, 1)).thenReturn(expected);

        // 2. Act
        final CarPicture created = service.appendGalleryMedia(
                OWNER_ID, CAR_ID, new GalleryMediaUpload("clip.mov", "application/octet-stream", MP4));

        // 3. Assert
        Assertions.assertSame(expected, created);
    }

    @Test
    void testAppendGalleryMediaToAMissingCarIsNotFound() {
        // 1. Arrange
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.empty());
        final GalleryMediaUpload photo = new GalleryMediaUpload("car.png", "image/png", PNG);

        // 2. Act / 3. Assert
        Assertions.assertThrows(
                CarNotFoundException.class, () -> service.appendGalleryMedia(OWNER_ID, CAR_ID, photo));
    }

    @Test
    void testAppendGalleryMediaToACarOfSomeoneElseIsNotFound() {
        // 1. Arrange
        givenAnOwnedCar();
        final GalleryMediaUpload photo = new GalleryMediaUpload("car.png", "image/png", PNG);

        // 2. Act / 3. Assert
        Assertions.assertThrows(
                CarNotFoundException.class, () -> service.appendGalleryMedia(OWNER_ID + 1, CAR_ID, photo));
    }

    @Test
    void testAppendGalleryMediaRejectsAPageNamedLikeAVideo() {
        // 1. Arrange
        givenAnOwnedCar();
        givenAGalleryOfUpToEightItems();
        final GalleryMediaUpload page = new GalleryMediaUpload("page.mp4", "text/html", "<script></script>".getBytes());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarValidationException.class, () -> service.appendGalleryMedia(OWNER_ID, CAR_ID, page));
    }

    @Test
    void testAppendGalleryMediaRejectsMarkupDeclaredAsAVideo() {
        // 1. Arrange
        givenAnOwnedCar();
        givenAGalleryOfUpToEightItems();
        final GalleryMediaUpload page = new GalleryMediaUpload("clip.mp4", "video/mp4", "<script></script>".getBytes());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarValidationException.class, () -> service.appendGalleryMedia(OWNER_ID, CAR_ID, page));
    }

    @Test
    void testAttachGalleryMediaRejectsMoreNonEmptyUploadsThanThePolicyAllows() {
        // 1. Arrange
        Mockito.when(carGalleryUploadPolicy.getMaxItems()).thenReturn(2);
        final GalleryMediaUpload photo = new GalleryMediaUpload("car.png", "image/png", PNG);

        // 2. Act
        final CarValidationException thrown = Assertions.assertThrows(
                CarValidationException.class,
                () -> service.attachGalleryMedia(OWNER_ID, CAR_ID, List.of(photo, photo, photo), 1));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_GALLERY_TOO_MANY_ITEMS, thrown.getMessageCode());
    }

    @Test
    void testAttachGalleryMediaAllowsEmptyUploadsAlongsideTheMaximum() {
        // 1. Arrange
        Mockito.when(carGalleryUploadPolicy.getMaxItems()).thenReturn(2);
        givenThePngIsStored();
        final GalleryMediaUpload photo = new GalleryMediaUpload("car.png", "image/png", PNG);
        final GalleryMediaUpload empty = new GalleryMediaUpload("empty.png", "image/png", new byte[0]);
        final StoredGallery gallery = new StoredGallery();
        service = new CarGalleryMediaServiceImpl(
                imageService, storedFileService,
                Mockito.mock(CarPictureService.class, AdditionalAnswers.delegatesTo(gallery)),
                carService, carGalleryUploadPolicy);

        // 2. Act
        service.attachGalleryMedia(OWNER_ID, CAR_ID, List.of(photo, empty, photo), 1);

        // 3. Assert
        Assertions.assertEquals(Map.of(1, IMAGE_ID, 2, IMAGE_ID), gallery.imageByOrder);
    }

    /** The photos of a gallery by the place each one takes. */
    public static final class StoredGallery {

        private final Map<Integer, Long> imageByOrder = new HashMap<>();

        public CarPicture createCarPicture(final long carId, final long imageId, final int displayOrder) {
            imageByOrder.put(displayOrder, imageId);
            return Mockito.mock(CarPicture.class);
        }
    }

    /** A gallery with one free place until the lock is granted: another upload took it during the wait. */
    public final class GalleryFilledDuringTheWait {

        private long items = 7;

        public Optional<Car> getCarById(final long carId) {
            return carService.getCarById(carId);
        }

        public void lockForGalleryWrite(final long ownerId, final long carId) {
            items = 8;
        }

        public long countByCarId(final long carId) {
            return items;
        }
    }
}
