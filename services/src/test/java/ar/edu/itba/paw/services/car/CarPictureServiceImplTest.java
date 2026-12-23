package ar.edu.itba.paw.services.car;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.AdditionalAnswers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarLastPictureException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CarPictureNotFoundException;
import ar.edu.itba.paw.exception.image.ImageValidationException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarPicture;
import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarPictureSummary;
import ar.edu.itba.paw.persistence.car.CarPictureDao;
import ar.edu.itba.paw.services.file.ImageService;
import ar.edu.itba.paw.services.file.StoredFileService;

@ExtendWith(MockitoExtension.class)
public class CarPictureServiceImplTest {

    @Mock
    private CarPictureDao carPictureDao;

    @Mock
    private ImageService imageService;

    @Mock
    private StoredFileService storedFileService;

    @Mock
    private CarService carService;

    @InjectMocks
    private CarPictureServiceImpl carPictureService;

    @Test
    public void testDeleteCarPictureForCarRejectsTheOnlyPhotoOfAnActiveCar() {
        // 1.Arrange
        final Car car = car(1L, Car.Status.ACTIVE);
        Mockito.when(carService.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(carPictureDao.getCarPictureById(10L)).thenReturn(Optional.of(photo(10L, car)));
        Mockito.when(carPictureDao.countPhotosByCarId(1L)).thenReturn(1L);

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarLastPictureException.class,
                () -> carPictureService.deleteCarPictureForCar(1L, 10L));
    }

    @Test
    public void testDeleteCarPictureForCarDecidesWithTheStateReadUnderTheLock() {
        // 1.Arrange — another request reactivated the car before this one got the lock
        final CarChangedDuringTheWait gallery =
                new CarChangedDuringTheWait(car(1L, Car.Status.PAUSED), 1, Car.Status.ACTIVE, 1);

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarLastPictureException.class,
                () -> serviceOver(gallery).deleteCarPictureForCar(1L, 10L));
    }

    @Test
    public void testDeleteCarPictureForCarCountsThePhotosUnderTheLock() {
        // 1.Arrange — another removal of this car's photos ended before this one got the lock
        final CarChangedDuringTheWait gallery =
                new CarChangedDuringTheWait(car(1L, Car.Status.ACTIVE), 2, Car.Status.ACTIVE, 1);

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarLastPictureException.class,
                () -> serviceOver(gallery).deleteCarPictureForCar(1L, 10L));
    }

    @Test
    public void testDeleteCarPictureForCarWhenPictureDoesNotExist() {
        // 1.Arrange
        Mockito.when(carService.getCarById(1L)).thenReturn(Optional.of(car(1L, Car.Status.ACTIVE)));
        Mockito.when(carPictureDao.getCarPictureById(10L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarPictureNotFoundException.class,
                () -> carPictureService.deleteCarPictureForCar(1L, 10L));
    }

    @Test
    public void testDeleteCarPictureForCarWhenPictureBelongsToAnotherCar() {
        // 1.Arrange
        Mockito.when(carService.getCarById(1L)).thenReturn(Optional.of(car(1L, Car.Status.ACTIVE)));
        Mockito.when(carPictureDao.getCarPictureById(10L))
                .thenReturn(Optional.of(photo(10L, car(3L, Car.Status.ACTIVE))));

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarPictureNotFoundException.class,
                () -> carPictureService.deleteCarPictureForCar(1L, 10L));
    }

    @Test
    public void testDeleteCarPictureForCarWhenTheCarDoesNotExist() {
        // 1.Arrange
        Mockito.when(carService.getCarById(1L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarNotFoundException.class,
                () -> carPictureService.deleteCarPictureForCar(1L, 10L));
    }

    private static Car car(final long carId, final Car.Status status) {
        return Car.builder()
                .id(carId)
                .owner(User.identities(2L, "o@test.com", "O", "O"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(status)
                .build();
    }

    private static CarPicture photo(final long pictureId, final Car car) {
        final OffsetDateTime createdAt = OffsetDateTime.parse("2026-01-01T10:00:00Z");
        final Image image = Image.identified(2L, "photo.jpg", "image/jpeg", new byte[] {1});
        return CarPicture.identifiedForImage(pictureId, car, image, 1, createdAt, createdAt);
    }

    @Test
    public void testCreateCarPictureWhenImageExists() {
        // 1. Arrange
        final long carId = 1L;
        final long imageId = 2L;
        final int displayOrder = 3;
        final OffsetDateTime createdAt = OffsetDateTime.parse("2026-01-01T10:00:00Z");
        final OffsetDateTime updatedAt = OffsetDateTime.parse("2026-01-02T10:00:00Z");
        final byte[] data = {0x01, 0x02};
        final Image image = Image.identified(imageId, "photo.jpg", "image/jpeg", data);
        final CarPicture carPicture = CarPicture.identifiedForImage(10L, Mockito.mock(Car.class), image, displayOrder, createdAt, updatedAt);

        Mockito.when(imageService.getImageById(imageId)).thenReturn(Optional.of(image));
        Mockito.when(carPictureDao.createCarPicture(carId, imageId, displayOrder)).thenReturn(carPicture);

        // 2. Act
        final CarPicture result = carPictureService.createCarPicture(carId, imageId, displayOrder);

        // 3. Assert
        Assertions.assertNotNull(result);
        Assertions.assertSame(carPicture, result);
    }

    @Test
    public void testCreateCarPictureWhenImageDoesNotExist() {
        // 1. Arrange
        final long carId = 1L;
        final long imageId = 2L;
        final int displayOrder = 1;
        Mockito.when(imageService.getImageById(imageId)).thenReturn(Optional.empty());

        // 2. Act and 3. Assert
        final ImageValidationException ex = Assertions.assertThrows(
                ImageValidationException.class,
                () -> carPictureService.createCarPicture(carId, imageId, displayOrder));
        Assertions.assertEquals(MessageKeys.IMAGE_INVALID_ID, ex.getMessageCode());
    }

    @Test
    public void testCreateCarPictureWhenImageIdNotPositive() {
        // 1. Arrange
        final long carId = 1L;
        final long imageId = 0L;
        final int displayOrder = 1;

        // 2. Act and 3. Assert
        final ImageValidationException ex = Assertions.assertThrows(
                ImageValidationException.class,
                () -> carPictureService.createCarPicture(carId, imageId, displayOrder));
        Assertions.assertEquals(MessageKeys.IMAGE_INVALID_ID, ex.getMessageCode());
    }

    @Test
    public void testCreateCarPictureFromVideoWhenStoredFileExists() {
        // 1. Arrange
        final long carId = 1L;
        final long storedFileId = 99L;
        final int displayOrder = 1;
        final OffsetDateTime createdAt = OffsetDateTime.parse("2026-01-01T10:00:00Z");
        final OffsetDateTime updatedAt = OffsetDateTime.parse("2026-01-02T10:00:00Z");
        final StoredFile storedFile = StoredFile.identified(
                storedFileId,
                User.identities(2L, "u@test.com", "U", "U"),
                "clip.mp4",
                "video/mp4",
                new byte[] {1},
                createdAt);
        final CarPicture carPicture = CarPicture.forVideo(
                Mockito.mock(Car.class), storedFile, displayOrder, createdAt, updatedAt);

        Mockito.when(storedFileService.findById(storedFileId)).thenReturn(Optional.of(storedFile));
        Mockito.when(carPictureDao.createCarPictureFromVideo(carId, storedFileId, displayOrder))
                .thenReturn(carPicture);

        // 2. Act
        final CarPicture result = carPictureService.createCarPictureFromVideo(carId, storedFileId, displayOrder);

        // 3. Assert
        Assertions.assertNotNull(result);
        Assertions.assertSame(carPicture, result);
    }

    @Test
    public void testCreateCarPictureFromVideoWhenStoredFileDoesNotExist() {
        // 1. Arrange
        final long carId = 1L;
        final long storedFileId = 100L;
        final int displayOrder = 1;
        Mockito.when(storedFileService.findById(storedFileId)).thenReturn(Optional.empty());

        // 2. Act and 3. Assert
        final ImageValidationException ex = Assertions.assertThrows(
                ImageValidationException.class,
                () -> carPictureService.createCarPictureFromVideo(carId, storedFileId, displayOrder));
        Assertions.assertEquals(MessageKeys.IMAGE_INVALID_ID, ex.getMessageCode());
    }

    @Test
    public void testFindSummariesByCarPaginatedReturnsSqlPage() {
        // 1.Arrange
        final CarPictureSummary third = new CarPictureSummary(12L, 11L, 3, "image/png", null);
        Mockito.when(carPictureDao.countByCarId(11L)).thenReturn(3L);
        Mockito.when(carPictureDao.findSummariesByCarIdOrderByDisplayOrderAsc(11L, 2, 2)).thenReturn(List.of(third));

        // 2. Act
        final Page<CarPictureSummary> page = carPictureService.findSummariesByCarPaginated(11L, 1, 2);

        // 3. Assert
        Assertions.assertEquals(List.of(third), page.getContent());
        Assertions.assertEquals(3L, page.getTotalItems());
        Assertions.assertEquals(2, page.getPageSize());
    }

    private CarPictureServiceImpl serviceOver(final CarChangedDuringTheWait gallery) {
        return new CarPictureServiceImpl(
                Mockito.mock(CarPictureDao.class, AdditionalAnswers.delegatesTo(gallery)),
                imageService,
                storedFileService,
                Mockito.mock(CarService.class, AdditionalAnswers.delegatesTo(gallery)));
    }

    /** A car whose status and number of photos another request changes while this one waits for the lock. */
    public static final class CarChangedDuringTheWait {

        private final Car car;
        private final Car.Status statusOnceLocked;
        private final long photosOnceLocked;
        private long photos;

        private CarChangedDuringTheWait(
                final Car car, final long photos, final Car.Status statusOnceLocked, final long photosOnceLocked) {
            this.car = car;
            this.photos = photos;
            this.statusOnceLocked = statusOnceLocked;
            this.photosOnceLocked = photosOnceLocked;
        }

        public Optional<Car> getCarById(final long carId) {
            return Optional.of(car);
        }

        public void lockForGalleryWrite(final long ownerId, final long carId) {
            car.setStatus(statusOnceLocked);
            photos = photosOnceLocked;
        }

        public Optional<CarPicture> getCarPictureById(final long pictureId) {
            return Optional.of(photo(pictureId, car));
        }

        public long countPhotosByCarId(final long carId) {
            return photos;
        }
    }
}
