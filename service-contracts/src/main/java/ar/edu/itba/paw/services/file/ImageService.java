package ar.edu.itba.paw.services.file;

import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.dto.file.BinaryContent;

/**
 * Binary image rows (profile, car pictures) with configured size limits.
 * Implementations use {@code ImageDao} for persistence; size rules come from configuration.
 */
public interface ImageService {
    /**
     * Stores bytes and metadata; validates size and content type per policy. Also stores the reduced copies
     * ({@link ImageSize}) the image needs, so small places do not download the original.
     */
    Image createImage(final String name, final String contentType, final byte[] data);

    /** Loads image metadata and payload when present. */
    Optional<Image> getImageById(final long id);

    /**
     * Loads inline bytes + content type for {@code id} and returns them as a detached
     * {@link BinaryContent} value object so download endpoints don't leak the JPA entity
     */
    Optional<BinaryContent> getImageContent(long id);

    /**
     * The {@code size} copy of image {@code id}, or the original when that copy was not generated (the image
     * already fits in that size, or its format could not be decoded). {@code null} means the original.
     */
    Optional<BinaryContent> getImageContent(long id, ImageSize size);

    /** Up to {@code limit} ids, ascending and above {@code afterId}, of the images whose copies were never built. */
    List<Long> findImageIdsWithUncheckedVariantsAfter(long afterId, int limit);

    /**
     * Builds the reduced copies image {@code imageId} is missing and marks it checked, in one transaction. A
     * small or undecodable image gets none and is marked checked all the same. Does nothing when the image is
     * gone or already checked.
     */
    void buildMissingVariants(long imageId);

    /** Removes the image row when it exists. */
    void deleteImage(long id);

    /** Maximum upload size in bytes ({@code app.upload.*}). */
    long getMaxImageBytes();

    /** Same limit expressed in whole megabytes rounded up (UI hints). */
    long getMaxImageMegabytesRoundedUp();
}
