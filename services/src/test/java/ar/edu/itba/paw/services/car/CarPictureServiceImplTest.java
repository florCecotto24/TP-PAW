package ar.edu.itba.paw.services.car;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
        final Car car = car(1L, Car.Status.PAUSED);
        Mockito.when(carService.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.doAnswer(invocation -> {
            car.setStatus(Car.Status.ACTIVE);
            return null;
        }).when(carService).lockForGalleryWrite(2L, 1L);
        Mockito.when(carPictureDao.getCarPictureById(10L)).thenReturn(Optional.of(photo(10L, car)));
        Mockito.when(carPictureDao.countPhotosByCarId(1L)).thenReturn(1L);

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarLastPictureException.class,
                () -> carPictureService.deleteCarPictureForCar(1L, 10L));
    }

    @Test
    public void testDeleteCarPictureForCarCountsThePhotosUnderTheLock() {
        // 1.Arrange — another removal of this car's photos ended before this one got the lock
        final Car car = car(1L, Car.Status.ACTIVE);
        final AtomicLong photos = new AtomicLong(2);
        Mockito.when(carService.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.doAnswer(invocation -> {
            photos.set(1);
            return null;
        }).when(carService).lockForGalleryWrite(2L, 1L);
        Mockito.when(carPictureDao.getCarPictureById(10L)).thenReturn(Optional.of(photo(10L, car)));
        Mockito.when(carPictureDao.countPhotosByCarId(1L)).thenAnswer(invocation -> photos.get());

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarLastPictureException.class,
                () -> carPictureService.deleteCarPictureForCar(1L, 10L));
    }

    @Test
    public void testCountPhotosByCarIdAnswersThePhotosOfTheGallery() {
        // 1.Arrange
        Mockito.when(carPictureDao.countPhotosByCarId(1L)).thenReturn(2L);

        // 2.Act
        final long photos = carPictureService.countPhotosByCarId(1L);

        // 3.Assert
        Assertions.assertEquals(2L, photos);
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

    @Test
    public void testCountByCarIdCountsTheWholeGallery() {
        // 1.Arrange
        Mockito.when(carPictureDao.countByCarId(1L)).thenReturn(3L);

        // 2.Act / 3.Assert
        Assertions.assertEquals(3L, carPictureService.countByCarId(1L));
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

        // 2. Execute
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

        // 2. Execute and 3. Assert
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

        // 2. Execute and 3. Assert
        final ImageValidationException ex = Assertions.assertThrows(
                ImageValidationException.class,
                () -> carPictureService.createCarPicture(carId, imageId, displayOrder));
        Assertions.assertEquals(MessageKeys.IMAGE_INVALID_ID, ex.getMessageCode());
    }

    @Test
    public void testGetCarPictureByIdWhenPictureExists() {
        // 1. Arrange
        final long pictureId = 50L;
        final long carId = 5L;
        final long imageId = 6L;
        final int displayOrder = 1;
        final OffsetDateTime createdAt = OffsetDateTime.parse("2026-03-01T12:00:00Z");
        final OffsetDateTime updatedAt = OffsetDateTime.parse("2026-03-02T12:00:00Z");
        final CarPicture carPicture = CarPicture.identifiedForImage(pictureId, Mockito.mock(Car.class), Image.identified(imageId, "img.jpg", "image/jpeg", new byte[0]), displayOrder, createdAt, updatedAt);
        Mockito.when(carPictureDao.getCarPictureById(pictureId)).thenReturn(Optional.of(carPicture));

        // 2. Execute
        final Optional<CarPicture> result = carPictureService.getCarPictureById(pictureId);

        // 3. Assert
        Assertions.assertTrue(result.isPresent());
        Assertions.assertSame(carPicture, result.get());
    }

    @Test
    public void testGetCarPictureByIdWhenPictureDoesNotExist() {
        // 1. Arrange
        final long pictureId = 51L;
        Mockito.when(carPictureDao.getCarPictureById(pictureId)).thenReturn(Optional.empty());

        // 2. Execute
        final Optional<CarPicture> result = carPictureService.getCarPictureById(pictureId);

        // 3. Assert
        Assertions.assertTrue(result.isEmpty());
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

        // 2. Execute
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

        // 2. Execute and 3. Assert
        final ImageValidationException ex = Assertions.assertThrows(
                ImageValidationException.class,
                () -> carPictureService.createCarPictureFromVideo(carId, storedFileId, displayOrder));
        Assertions.assertEquals(MessageKeys.IMAGE_INVALID_ID, ex.getMessageCode());
    }

    @Test
    public void testFindPrimaryPictureByCarIdReturnsFirstInDisplayOrder() {
        // 1.Arrange
        final long carId = 9L;
        final OffsetDateTime createdAt = OffsetDateTime.parse("2026-03-01T12:00:00Z");
        final OffsetDateTime updatedAt = OffsetDateTime.parse("2026-03-02T12:00:00Z");
        final CarPicture first = CarPicture.identifiedForImage(
                1L, Mockito.mock(Car.class), Image.identified(11L, "a.jpg", "image/jpeg", new byte[0]), 1, createdAt, updatedAt);
        Mockito.when(carPictureDao.findFirstByCarIdOrderByDisplayOrderAsc(carId)).thenReturn(Optional.of(first));

        // 2. Execute
        final Optional<CarPicture> primary = carPictureService.findPrimaryPictureByCarId(carId);

        // 3. Assert
        Assertions.assertTrue(primary.isPresent());
        Assertions.assertEquals(1L, primary.get().getId());
    }

    @Test
    public void testFindPrimaryPictureByCarIdWhenGalleryEmpty() {
        // 1.Arrange
        final long carId = 10L;
        Mockito.when(carPictureDao.findFirstByCarIdOrderByDisplayOrderAsc(carId)).thenReturn(Optional.empty());

        // 2. Execute
        final Optional<CarPicture> primary = carPictureService.findPrimaryPictureByCarId(carId);

        // 3. Assert
        Assertions.assertTrue(primary.isEmpty());
    }

    @Test
    public void testFindSummaryByCarAndIdReturnsThePictureOfTheCar() {
        // 1.Arrange
        final CarPictureSummary summary = new CarPictureSummary(10L, 1L, 2, "image/png", null);
        Mockito.when(carPictureDao.findSummaryByCarIdAndId(1L, 10L)).thenReturn(Optional.of(summary));

        // 2.Execute
        final Optional<CarPictureSummary> result = carPictureService.findSummaryByCarAndId(1L, 10L);

        // 3.Assert
        Assertions.assertSame(summary, result.orElseThrow());
    }

    @Test
    public void testFindSummariesByCarPaginatedReturnsSqlPage() {
        // 1.Arrange
        final CarPictureSummary third = new CarPictureSummary(12L, 11L, 3, "image/png", null);
        Mockito.when(carPictureDao.countByCarId(11L)).thenReturn(3L);
        Mockito.when(carPictureDao.findSummariesByCarIdOrderByDisplayOrderAsc(11L, 2, 2)).thenReturn(List.of(third));

        // 2. Execute
        final Page<CarPictureSummary> page = carPictureService.findSummariesByCarPaginated(11L, 1, 2);

        // 3. Assert
        Assertions.assertEquals(List.of(third), page.getContent());
        Assertions.assertEquals(3L, page.getTotalItems());
        Assertions.assertEquals(2, page.getPageSize());
    }
}
