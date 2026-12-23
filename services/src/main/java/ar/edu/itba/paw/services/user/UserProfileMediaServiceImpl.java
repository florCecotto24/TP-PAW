package ar.edu.itba.paw.services.user;


import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.InvalidProfileDocumentException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserDocumentType;
import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.models.util.media.BinaryMagicBytes;
import ar.edu.itba.paw.models.util.media.ContentTypes;
import ar.edu.itba.paw.policy.ProfileDocumentUploadPolicy;

import ar.edu.itba.paw.services.file.ImageService;
import ar.edu.itba.paw.services.file.StoredFileService;

/**
 * Writes and reads of the profile picture and the KYC documents. {@link UserServiceImpl} delegates here, so the
 * user row itself changes only through the setters of {@link UserService}, never through {@code UserDao}.
 */
@Service
public class UserProfileMediaServiceImpl implements UserProfileMediaService {

    private final UserService userService;
    private final ImageService imageService;
    private final StoredFileService storedFileService;
    private final ProfileDocumentUploadPolicy profileDocumentUploadPolicy;

    /**
     * {@code @Lazy} on {@link UserService} breaks the bidirectional cycle with {@link UserServiceImpl}
     * (which injects this one for {@code updateProfilePicture} and {@code uploadProfileDocument}).
     */
    @Autowired
    public UserProfileMediaServiceImpl(
            @Lazy final UserService userService,
            final ImageService imageService,
            final StoredFileService storedFileService,
            final ProfileDocumentUploadPolicy profileDocumentUploadPolicy) {
        this.userService = userService;
        this.imageService = imageService;
        this.storedFileService = storedFileService;
        this.profileDocumentUploadPolicy = profileDocumentUploadPolicy;
    }

    @Override
    @Transactional
    public boolean updateProfilePicture(
            final long userId,
            final String originalFilename,
            final String contentType,
            final byte[] data) {
        // Lock before reading the previous file id: a concurrent replacement waits and sees ours.
        final User user = userService.getUserByIdForUpdate(userId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        final String safeName = originalFilename != null && !originalFilename.isBlank() ? originalFilename : "profile";
        final String safeType = ContentTypes.orGeneric(contentType);
        final Image created = imageService.createImage(safeName, safeType, data);
        final Long previousId = user.getProfilePictureId().orElse(null);
        userService.updateProfilePictureFk(userId, created.getId());
        if (previousId != null && !previousId.equals(created.getId())) {
            imageService.deleteImage(previousId);
        }
        return previousId == null;
    }

    @Override
    @Transactional
    public void clearProfilePicture(final long userId) {
        // Lock before reading the previous file id: a concurrent replacement waits and sees ours.
        final User user = userService.getUserByIdForUpdate(userId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        final Long previousId = user.getProfilePictureId().orElse(null);
        userService.updateProfilePictureFk(userId, null);
        if (previousId != null) {
            imageService.deleteImage(previousId);
        }
    }

    @Override
    @Transactional
    public boolean uploadProfileDocument(
            final long userId,
            final UserDocumentType documentType,
            final String originalFilename,
            final String contentType,
            final byte[] data) {
        if (documentType == null
                || originalFilename == null || originalFilename.isBlank()
                || !StoredFile.isAllowedPaymentReceiptContentType(contentType)) {
            throw new InvalidProfileDocumentException(MessageKeys.USER_PROFILE_DOCUMENT_INVALID);
        }
        final int length = data == null ? 0 : data.length;
        if (length <= 0) {
            throw new InvalidProfileDocumentException(MessageKeys.USER_PROFILE_DOCUMENT_INVALID);
        }
        if (!BinaryMagicBytes.matchesDeclared(contentType, data)) {
            throw new InvalidProfileDocumentException(MessageKeys.USER_PROFILE_DOCUMENT_INVALID);
        }
        if (length > profileDocumentUploadPolicy.getMaxBytes()) {
            throw new InvalidProfileDocumentException(
                    MessageKeys.USER_PROFILE_DOCUMENT_TOO_LARGE,
                    profileDocumentUploadPolicy.getMaxMegabytesRoundedUp());
        }
        // The uploaded file is what publishing and reserving ask for. The validated flag only says that an
        // admin reviewed it and blocks nothing: false after a user uploads, true when an admin uploads their own.
        // Lock before reading the previous file id: a concurrent replacement waits and sees ours.
        final User user = userService.getUserByIdForUpdate(userId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        final boolean autoValidated = user.isAdmin();
        final Long previousFileId = switch (documentType) {
            case LICENSE -> user.getLicenseFileId().orElse(null);
            case IDENTITY -> user.getIdentityFileId().orElse(null);
        };
        final StoredFile stored = storedFileService.create(userId, originalFilename, contentType, data);
        switch (documentType) {
            case LICENSE -> userService.updateLicenseDocumentFk(userId, stored.getId(), autoValidated);
            case IDENTITY -> userService.updateIdentityDocumentFk(userId, stored.getId(), autoValidated);
        }
        if (previousFileId != null && previousFileId > 0 && !previousFileId.equals(stored.getId())) {
            storedFileService.deleteById(previousFileId);
        }
        return previousFileId == null || previousFileId <= 0;
    }

    @Override
    @Transactional
    public void clearProfileDocument(final long userId, final UserDocumentType documentType) {
        // Lock before reading the previous file id: a concurrent replacement waits and sees ours.
        final User user = userService.getUserByIdForUpdate(userId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        if (documentType == null) {
            throw new InvalidProfileDocumentException(MessageKeys.USER_PROFILE_DOCUMENT_INVALID);
        }
        final Long previousFileId = switch (documentType) {
            case LICENSE -> user.getLicenseFileId().orElse(null);
            case IDENTITY -> user.getIdentityFileId().orElse(null);
        };
        switch (documentType) {
            case LICENSE -> userService.clearLicenseDocumentFk(userId);
            case IDENTITY -> userService.clearIdentityDocumentFk(userId);
        }
        if (previousFileId != null && previousFileId > 0) {
            storedFileService.deleteById(previousFileId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BinaryContent> findProfileDocumentContent(
            final long userId, final UserDocumentType documentType) {
        final User user = userService.getUserById(userId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        if (documentType == null) {
            return Optional.empty();
        }
        return (switch (documentType) {
            case LICENSE -> user.getLicenseFileId();
            case IDENTITY -> user.getIdentityFileId();
        })
                .flatMap(storedFileService::findById)
                .map(sf -> new BinaryContent(sf.getData(), sf.getContentType(), sf.getFileName()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BinaryContent> findProfilePictureContent(final long userId, final ImageSize size) {
        final User user = userService.getUserById(userId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        return user.getProfilePictureId()
                .flatMap(imageId -> imageService.getImageContent(imageId, size));
    }
}
