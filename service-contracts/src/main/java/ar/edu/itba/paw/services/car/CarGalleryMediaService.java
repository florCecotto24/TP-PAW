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
     */
    CarPicture appendGalleryMedia(long ownerId, long carId, GalleryMediaUpload media);

    void attachGalleryMedia(
            long ownerId, long carId, List<GalleryMediaUpload> galleryMedia, int startingDisplayOrder);
}
