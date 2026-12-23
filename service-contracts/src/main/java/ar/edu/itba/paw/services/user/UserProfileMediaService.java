package ar.edu.itba.paw.services.user;


import java.util.Optional;

import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.UserDocumentType;
import ar.edu.itba.paw.models.dto.file.BinaryContent;

/**
 * Writes and reads of the profile picture and the KYC documents. {@link UserService} exposes the same
 * operations and delegates here.
 */
public interface UserProfileMediaService {

    /** See {@link UserService#updateProfilePicture(long, String, String, byte[])}. */
    boolean updateProfilePicture(long userId, String originalFilename, String contentType, byte[] data);

    /** See {@link UserService#clearProfilePicture(long)}. */
    void clearProfilePicture(long userId);

    /** See {@link UserService#uploadProfileDocument(long, UserDocumentType, String, String, byte[])}. */
    boolean uploadProfileDocument(
            long userId, UserDocumentType documentType, String originalFilename, String contentType, byte[] data);

    /** See {@link UserService#clearProfileDocument(long, UserDocumentType)}. */
    void clearProfileDocument(long userId, UserDocumentType documentType);

    /** The file of the user's document slot; empty when the user does not exist or the slot has none. */
    Optional<StoredFile> findProfileDocument(long userId, UserDocumentType documentType);

    /**
     * The user's document of that type, detached from the JPA entity for the download endpoints; empty when the
     * user does not exist or the slot has no file.
     */
    Optional<BinaryContent> findProfileDocumentContent(long userId, UserDocumentType documentType);
}
