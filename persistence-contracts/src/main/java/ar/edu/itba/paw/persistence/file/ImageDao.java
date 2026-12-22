package ar.edu.itba.paw.persistence.file;

import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.domain.file.ImageVariant;
import java.util.List;
import java.util.Optional;

/** Image blobs referenced by profile and car gallery flows. */
public interface ImageDao {
    Image createImage(final String name, final String contentType, final byte[] data);

    Optional<Image> getImageById(final long id);

    void deleteImage(long id);

    /** Stores a reduced copy of image {@code imageId}; at most one per size (UNIQUE (image_id, variant_size)). */
    ImageVariant createVariant(long imageId, ImageSize size, String contentType, byte[] data);

    /** The stored {@code size} copy of the image, if one was generated. Never loads the original bytes. */
    Optional<ImageVariant> findVariant(long imageId, ImageSize size);

    /** Up to {@code limit} ids, ascending and above {@code afterId}, of the images whose copies were never built. */
    List<Long> findImageIdsWithUncheckedVariantsAfter(long afterId, int limit);

    /** Records that the copies image {@code imageId} needs exist. Does nothing when the image is gone. */
    void markVariantsChecked(long imageId);
}
