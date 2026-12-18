package ar.edu.itba.paw.services.file;

import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;

import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.domain.file.ImageVariant;
import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.persistence.file.ImageDao;
import ar.edu.itba.paw.util.UploadBinaryMegabyte;

@ExtendWith(MockitoExtension.class)
public class ImageServiceImplTest {

    @Mock
    private ImageDao imageDao;

    @Mock
    private Environment environment;

    private ImageServiceImpl imageService;

    @BeforeEach
    public void setUp() {
        Mockito.when(environment.getProperty(UploadBinaryMegabyte.PROPERTY_BYTES_PER_BINARY_MB, Integer.class))
                .thenReturn(null);
        Mockito.when(environment.getProperty(UploadBinaryMegabyte.PROPERTY_MAX_IMAGE_MB, Long.class)).thenReturn(1L);
        imageService = new ImageServiceImpl(imageDao, environment);
    }

    @Test
    public void testGetImageByIdWhenImageExists() {
        // 1. Arrange
        final byte[] imageData = {0x00, 0x01, 0x02, 0x03};
        final Image image = Image.identified(1L, "imageName", "image/png", imageData);
        Mockito.when(imageDao.getImageById(1L)).thenReturn(Optional.of(image));

        // 2. Execute
        final Optional<Image> result = imageService.getImageById(1L);

        // 3. Assert
        Assertions.assertTrue(result.isPresent());
        Assertions.assertEquals(image.getId(), result.get().getId());
        Assertions.assertEquals(image.getName(), result.get().getName());
        Assertions.assertEquals(image.getContentType(), result.get().getContentType());
        Assertions.assertArrayEquals(image.getData(), result.get().getData());
    }

    @Test
    public void testGetImageByIdWhenImageDoesNotExist() {
        // 1. Arrange
        Mockito.when(imageDao.getImageById(1L)).thenReturn(Optional.empty());

        // 2. Execute
        final Optional<Image> result = imageService.getImageById(1L);

        // 3. Assert
        Assertions.assertFalse(result.isPresent());
    }

    @Test
    public void testCreateImage() {
        // 1. Arrange — PNG magic bytes so BinaryMagicBytes accepts the payload
        final byte[] imageData = {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0x00};
        final Image image = Image.identified(1L, "imageName", "image/png", imageData);
        Mockito.when(imageDao.createImage("imageName", "image/png", imageData)).thenReturn(image);

        // 2. Execute
        final Image result = imageService.createImage("imageName", "image/png", imageData);

        // 3. Assert
        Assertions.assertNotNull(result);
        Assertions.assertEquals(image.getId(), result.getId());
        Assertions.assertEquals(image.getName(), result.getName());
        Assertions.assertEquals(image.getContentType(), result.getContentType());
        Assertions.assertEquals(image.getData(), result.getData());
    }

    @Test
    public void testGetImageContentServesTheStoredReducedCopy() {
        // 1. Arrange
        final Image image = Image.identified(1L, "car.jpg", "image/jpeg", new byte[] {1, 2, 3});
        Mockito.when(imageDao.findVariant(1L, ImageSize.THUMB))
                .thenReturn(Optional.of(ImageVariant.of(image, ImageSize.THUMB, "image/jpeg", new byte[] {9})));

        // 2. Act
        final BinaryContent content = imageService.getImageContent(1L, ImageSize.THUMB).orElseThrow();

        // 3. Assert
        Assertions.assertArrayEquals(new byte[] {9}, content.getBytes());
    }

    @Test
    public void testGetImageContentServesTheOriginalWhenThatSizeWasNotGenerated() {
        // 1. Arrange — e.g. the original already fits in medium, or its format could not be decoded
        final Image image = Image.identified(1L, "car.avif", "image/avif", new byte[] {1, 2, 3});
        Mockito.when(imageDao.findVariant(1L, ImageSize.MEDIUM)).thenReturn(Optional.empty());
        Mockito.when(imageDao.getImageById(1L)).thenReturn(Optional.of(image));

        // 2. Act
        final BinaryContent content = imageService.getImageContent(1L, ImageSize.MEDIUM).orElseThrow();

        // 3. Assert
        Assertions.assertArrayEquals(new byte[] {1, 2, 3}, content.getBytes());
    }

    @Test
    public void testGetImageContentWithoutSizeServesTheOriginal() {
        // 1. Arrange
        final Image image = Image.identified(1L, "car.jpg", "image/jpeg", new byte[] {1, 2, 3});
        Mockito.when(imageDao.getImageById(1L)).thenReturn(Optional.of(image));

        // 2. Act
        final BinaryContent content = imageService.getImageContent(1L, null).orElseThrow();

        // 3. Assert
        Assertions.assertArrayEquals(new byte[] {1, 2, 3}, content.getBytes());
    }
}
