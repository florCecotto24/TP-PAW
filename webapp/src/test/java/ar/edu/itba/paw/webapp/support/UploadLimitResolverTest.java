package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;

import javax.ws.rs.core.MediaType;

import org.glassfish.jersey.media.multipart.FormDataBodyPart;
import org.glassfish.jersey.media.multipart.FormDataContentDisposition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.policy.CarGalleryUploadPolicy;
import ar.edu.itba.paw.policy.ChatAttachmentUploadPolicy;
import ar.edu.itba.paw.policy.PaymentReceiptUploadPolicy;
import ar.edu.itba.paw.policy.ProfileDocumentUploadPolicy;
import ar.edu.itba.paw.services.file.ImageService;

@ExtendWith(MockitoExtension.class)
class UploadLimitResolverTest {

    @Mock
    private CarGalleryUploadPolicy carGalleryUploadPolicy;
    @Mock
    private ChatAttachmentUploadPolicy chatAttachmentUploadPolicy;
    @Mock
    private PaymentReceiptUploadPolicy paymentReceiptUploadPolicy;
    @Mock
    private ProfileDocumentUploadPolicy profileDocumentUploadPolicy;
    @Mock
    private ImageService imageService;

    @InjectMocks
    private UploadLimitResolver uploadLimitResolver;

    @ParameterizedTest
    @CsvSource({"video/mp4, clip.mp4", "application/octet-stream, clip.mov"})
    void testAGalleryVideoTakesTheVideoLimit(final String contentType, final String fileName) {
        // 1.Arrange
        Mockito.when(carGalleryUploadPolicy.getMaxVideoBytes()).thenReturn(2500);
        Mockito.when(carGalleryUploadPolicy.getMaxVideoMegabytesRoundedUp()).thenReturn(25);

        // 2.Act
        final UploadLimit limit = uploadLimitResolver.galleryMedia(part(contentType, fileName));

        // 3.Assert
        assertEquals(new UploadLimit(2500, "car.gallery.video.tooLarge", 25), limit);
    }

    @ParameterizedTest
    @CsvSource({"image/png, photo.png", "image/png, photo.mp4", "text/plain, notes.txt"})
    void testAnyOtherGalleryPartTakesTheImageLimit(final String contentType, final String fileName) {
        // 1.Arrange
        Mockito.when(carGalleryUploadPolicy.getMaxImageBytes()).thenReturn(2000);
        Mockito.when(carGalleryUploadPolicy.getMaxImageMegabytesRoundedUp()).thenReturn(20);

        // 2.Act
        final UploadLimit limit = uploadLimitResolver.galleryMedia(part(contentType, fileName));

        // 3.Assert
        assertEquals(new UploadLimit(2000, "image.file.tooLarge", 20), limit);
    }

    @Test
    void testACarInsuranceTakesTheProfileDocumentLimitWithItsOwnMessage() {
        // 1.Arrange
        Mockito.when(profileDocumentUploadPolicy.getMaxBytes()).thenReturn(500);
        Mockito.when(profileDocumentUploadPolicy.getMaxMegabytesRoundedUp()).thenReturn(5);

        // 2.Act
        final UploadLimit limit = uploadLimitResolver.carInsurance();

        // 3.Assert
        assertEquals(new UploadLimit(500, "car.insurance.tooLarge", 5), limit);
    }

    @Test
    void testAPublishTakesAFullGalleryOfVideosTheInsuranceAndTheForm() {
        // 1.Arrange
        Mockito.when(carGalleryUploadPolicy.getMaxItems()).thenReturn(8);
        Mockito.when(carGalleryUploadPolicy.getMaxImageBytes()).thenReturn(200_000_000);
        Mockito.when(carGalleryUploadPolicy.getMaxVideoBytes()).thenReturn(300_000_000);
        Mockito.when(profileDocumentUploadPolicy.getMaxBytes()).thenReturn(500);

        // 2.Act
        final long maxBytes = uploadLimitResolver.multipartMaxBytes(MultipartUpload.Kind.CAR_PUBLISH);

        // 3.Assert
        assertEquals(2_400_000_000L + 500 + 16 * 1024 + 10 * 4 * 1024, maxBytes);
    }

    @Test
    void testACarPictureTakesOneFileOfTheBiggestType() {
        // 1.Arrange
        Mockito.when(carGalleryUploadPolicy.getMaxImageBytes()).thenReturn(2000);
        Mockito.when(carGalleryUploadPolicy.getMaxVideoBytes()).thenReturn(2500);

        // 2.Act
        final long maxBytes = uploadLimitResolver.multipartMaxBytes(MultipartUpload.Kind.CAR_PICTURE);

        // 3.Assert
        assertEquals(2500 + 4 * 1024, maxBytes);
    }

    @Test
    void testAChatMessageTakesItsAttachmentAndItsText() {
        // 1.Arrange
        Mockito.when(chatAttachmentUploadPolicy.getMaxBytes()).thenReturn(2500);

        // 2.Act
        final long maxBytes = uploadLimitResolver.multipartMaxBytes(MultipartUpload.Kind.CHAT_MESSAGE);

        // 3.Assert
        assertEquals(2500 + 16 * 1024 + 2 * 4 * 1024, maxBytes);
    }

    @Test
    void testAReviewTakesItsImageAndItsFields() {
        // 1.Arrange
        Mockito.when(imageService.getMaxImageBytes()).thenReturn(2000L);

        // 2.Act
        final long maxBytes = uploadLimitResolver.multipartMaxBytes(MultipartUpload.Kind.REVIEW);

        // 3.Assert
        assertEquals(2000 + 16 * 1024 + 4 * 4 * 1024, maxBytes);
    }

    private static FormDataBodyPart part(final String contentType, final String fileName) {
        return new FormDataBodyPart(
                FormDataContentDisposition.name("pictures").fileName(fileName).build(),
                "content",
                MediaType.valueOf(contentType));
    }
}
