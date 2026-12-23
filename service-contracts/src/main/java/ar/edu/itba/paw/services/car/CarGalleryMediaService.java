package ar.edu.itba.paw.services.car;

import java.util.List;

import ar.edu.itba.paw.dto.GalleryMediaUpload;
import ar.edu.itba.paw.models.domain.car.CarPicture;

/**
 * Gallery media attach for publish / picture flows.
 * Uses {@link ar.edu.itba.paw.services.file.ImageService}, {@link ar.edu.itba.paw.services.file.StoredFileService},
 * and {@link CarPictureService} only — no {@code CarDao}.
 */
public interface CarGalleryMediaService {

    int countNonEmptyGalleryUploads(List<GalleryMediaUpload> galleryMedia);

    /** {@code true} when at least one non-empty upload is an image (videos alone do not count). */
    boolean hasNonEmptyImageUpload(List<GalleryMediaUpload> galleryMedia);

    /**
     * Adds one picture or video at the end of the car's gallery. Locks the car first, so reading the last
     * {@code displayOrder} and inserting the next one run one upload at a time (UNIQUE (car_id, display_order)).
     *
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException if {@code ownerId} has no such car
     * @throws ar.edu.itba.paw.exception.car.CarValidationException if the file is neither a photo nor a video, or
     *     the gallery already has {@link ar.edu.itba.paw.policy.CarGalleryUploadPolicy#getMaxItems()} of them
     * @throws ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException if the car is deactivated
     */
    CarPicture appendGalleryMedia(long ownerId, long carId, GalleryMediaUpload media);

    /**
     * Attaches the non-empty uploads in order starting at {@code startingDisplayOrder}.
     *
     * @throws ar.edu.itba.paw.exception.car.CarValidationException if the non-empty uploads exceed
     *     {@link ar.edu.itba.paw.policy.CarGalleryUploadPolicy#getMaxItems()} or a file is neither a photo nor a video
     */
    void attachGalleryMedia(
            long ownerId, long carId, List<GalleryMediaUpload> galleryMedia, int startingDisplayOrder);
}
