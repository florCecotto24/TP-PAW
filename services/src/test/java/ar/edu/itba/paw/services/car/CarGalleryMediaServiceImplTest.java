package ar.edu.itba.paw.services.car;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.dto.GalleryMediaUpload;
import ar.edu.itba.paw.models.domain.car.CarPicture;
import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.services.file.ImageService;
import ar.edu.itba.paw.services.file.StoredFileService;

@ExtendWith(MockitoExtension.class)
class CarGalleryMediaServiceImplTest {

    private static final long OWNER_ID = 5L;
    private static final long CAR_ID = 42L;
    private static final long IMAGE_ID = 9L;
    private static final byte[] PNG = {1, 2, 3};

    @Mock
    private ImageService imageService;
    @Mock
    private StoredFileService storedFileService;
    @Mock
    private CarPictureService carPictureService;
    @Mock
    private CarService carService;

    private CarGalleryMediaServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new CarGalleryMediaServiceImpl(imageService, storedFileService, carPictureService, carService);
        Mockito.when(imageService.createImage("car.png", "image/png", PNG))
                .thenReturn(Image.identified(IMAGE_ID, "car.png", "image/png", PNG));
    }

    @Test
    void testAppendGalleryMediaPlacesThePictureAfterTheLastOne() {
        // 1. Arrange — the gallery already has pictures up to order 3.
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
        final CarPicture expected = Mockito.mock(CarPicture.class);
        Mockito.when(carPictureService.findMaxDisplayOrderByCarId(CAR_ID)).thenReturn(0);
        Mockito.when(carPictureService.createCarPicture(CAR_ID, IMAGE_ID, 1)).thenReturn(expected);

        // 2. Act
        final CarPicture created = service.appendGalleryMedia(
                OWNER_ID, CAR_ID, new GalleryMediaUpload("car.png", "image/png", PNG));

        // 3. Assert
        Assertions.assertSame(expected, created);
    }
}
