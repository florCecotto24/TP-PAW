package ar.edu.itba.paw.services.user;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.InvalidProfileDocumentException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserDocumentType;
import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.policy.ProfileDocumentUploadPolicy;
import ar.edu.itba.paw.policy.ProfileDocumentUploadPolicyImpl;

import ar.edu.itba.paw.services.file.ImageService;
import ar.edu.itba.paw.services.file.StoredFileService;

import java.time.OffsetDateTime;
import java.util.Optional;

@ExtendWith(MockitoExtension.class)
public class UserProfileMediaServiceImplTest {

    @Mock
    private UserService userService;

    @Mock
    private ImageService imageService;

    @Mock
    private StoredFileService storedFileService;

    private UserProfileMediaServiceImpl profileMediaService;

    @BeforeEach
    public void setUp() {
        final Environment environment = Mockito.mock(Environment.class);
        Mockito.when(environment.getProperty("app.upload.bytes-per-binary-megabyte", Integer.class)).thenReturn(1048576);
        Mockito.when(environment.getProperty("app.upload.max-profile-document-megabytes", Long.class)).thenReturn(5L);
        final ProfileDocumentUploadPolicy profileDocumentUploadPolicy =
                new ProfileDocumentUploadPolicyImpl(environment);
        profileMediaService = new UserProfileMediaServiceImpl(
                userService, imageService, storedFileService, profileDocumentUploadPolicy);
    }

    @Test
    public void testUploadProfileDocumentRejectsInvalidType() {
        // 1. Arrange — plain-text payload is not an accepted profile-document content type

        // 2. Act
        final InvalidProfileDocumentException thrown = Assertions.assertThrows(
                InvalidProfileDocumentException.class,
                () -> profileMediaService.uploadProfileDocument(
                        1L, UserDocumentType.IDENTITY, "dni.txt", "text/plain", new byte[] {1, 2}));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.USER_PROFILE_DOCUMENT_INVALID, thrown.getMessageCode());
    }

    @Test
    public void testUploadProfileDocumentThrowsWhenUserMissing() {
        // 1. Arrange — valid PDF passes upload validation, but the user row does not exist
        final byte[] pdfBytes = {0x25, 0x50, 0x44, 0x46, 0x2d}; // "%PDF-" magic header
        Mockito.when(userService.getUserByIdForUpdate(1L)).thenReturn(Optional.empty());

        // 2. Act and 3. Assert
        Assertions.assertThrows(
                UserNotFoundException.class,
                () -> profileMediaService.uploadProfileDocument(
                        1L, UserDocumentType.LICENSE, "licencia.pdf", "application/pdf", pdfBytes));
    }

    @Test
    public void testUpdateProfilePictureReadsThePreviousPictureFromTheLockedUser() {
        // 1. Arrange — only the locking read knows the user: a plain read would answer "not found".
        final User user = User.identities(1L, "pic@test.com", "Pic", "User");
        Mockito.when(userService.getUserByIdForUpdate(1L)).thenReturn(Optional.of(user));
        Mockito.when(imageService.createImage("me.png", "image/png", new byte[] {1}))
                .thenReturn(Image.identified(9L, "me.png", "image/png", new byte[] {1}));

        // 2. Act / 3. Assert
        Assertions.assertDoesNotThrow(
                () -> profileMediaService.updateProfilePicture(1L, "me.png", "image/png", new byte[] {1}));
    }

    @Test
    public void testClearProfileDocumentThrowsWhenTheLockedUserIsMissing() {
        // 1. Arrange
        Mockito.when(userService.getUserByIdForUpdate(1L)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(UserNotFoundException.class,
                () -> profileMediaService.clearProfileDocument(1L, UserDocumentType.LICENSE));
    }

    @Test
    public void testFindProfileDocumentContentThrowsWhenUserMissing() {
        // 1. Arrange
        Mockito.when(userService.getUserById(1L)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(UserNotFoundException.class,
                () -> profileMediaService.findProfileDocumentContent(1L, UserDocumentType.LICENSE));
    }

    @Test
    public void testFindProfileDocumentContentIsEmptyWhenSlotIsEmpty() {
        // 1. Arrange
        final User user = User.identities(1L, "doc@test.com", "Doc", "User");
        Mockito.when(userService.getUserById(1L)).thenReturn(Optional.of(user));

        // 2. Act
        final Optional<BinaryContent> content =
                profileMediaService.findProfileDocumentContent(1L, UserDocumentType.LICENSE);

        // 3. Assert
        Assertions.assertTrue(content.isEmpty());
    }

    @Test
    public void testFindProfileDocumentContentReturnsStoredFileBytes() {
        // 1. Arrange
        final byte[] pdfBytes = {0x25, 0x50, 0x44, 0x46, 0x2d};
        final User uploader = User.identities(1L, "doc@test.com", "Doc", "User");
        final StoredFile stored = StoredFile.identified(
                42L, uploader, "license.pdf", "application/pdf", pdfBytes,
                OffsetDateTime.parse("2026-06-01T12:00:00Z"));
        final User user = User.builder()
                .id(1L)
                .email("doc@test.com")
                .forename("Doc")
                .surname("User")
                .licenseFile(stored)
                .build();
        Mockito.when(userService.getUserById(1L)).thenReturn(Optional.of(user));
        Mockito.when(storedFileService.findById(42L)).thenReturn(Optional.of(stored));

        // 2. Act
        final BinaryContent content =
                profileMediaService.findProfileDocumentContent(1L, UserDocumentType.LICENSE).orElseThrow();

        // 3. Assert
        Assertions.assertArrayEquals(pdfBytes, content.getBytes());
        Assertions.assertEquals("application/pdf", content.getContentType());
        Assertions.assertEquals("license.pdf", content.getFileName());
    }

    @Test
    public void testFindProfilePictureContentThrowsWhenUserMissing() {
        // 1. Arrange
        Mockito.when(userService.getUserById(1L)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(UserNotFoundException.class,
                () -> profileMediaService.findProfilePictureContent(1L, ImageSize.THUMB));
    }

    @Test
    public void testFindProfilePictureContentIsEmptyWhenUserHasNoPicture() {
        // 1. Arrange
        final User user = User.identities(1L, "pic@test.com", "Pic", "User");
        Mockito.when(userService.getUserById(1L)).thenReturn(Optional.of(user));

        // 2. Act
        final Optional<BinaryContent> content =
                profileMediaService.findProfilePictureContent(1L, ImageSize.THUMB);

        // 3. Assert
        Assertions.assertTrue(content.isEmpty());
    }

    @Test
    public void testFindProfilePictureContentReturnsImageBytes() {
        // 1. Arrange
        final byte[] pngBytes = {(byte) 0x89, 0x50, 0x4e, 0x47};
        final Image image = Image.identified(9L, "me.png", "image/png", pngBytes);
        final User user = User.builder()
                .id(1L)
                .email("pic@test.com")
                .forename("Pic")
                .surname("User")
                .profilePicture(image)
                .build();
        final BinaryContent expected = new BinaryContent(pngBytes, "image/png", "me.png");
        Mockito.when(userService.getUserById(1L)).thenReturn(Optional.of(user));
        Mockito.when(imageService.getImageContent(9L, ImageSize.THUMB)).thenReturn(Optional.of(expected));

        // 2. Act
        final BinaryContent content =
                profileMediaService.findProfilePictureContent(1L, ImageSize.THUMB).orElseThrow();

        // 3. Assert
        Assertions.assertSame(expected, content);
    }
}
