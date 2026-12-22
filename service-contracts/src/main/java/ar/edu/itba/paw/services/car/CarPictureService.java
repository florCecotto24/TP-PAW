package ar.edu.itba.paw.services.car;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.exception.car.CarLastPictureException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CarPictureNotFoundException;
import ar.edu.itba.paw.models.domain.car.CarPicture;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarPictureSummary;

import ar.edu.itba.paw.services.file.ImageService;
import ar.edu.itba.paw.services.file.StoredFileService;
/**
 * Links gallery media rows to a car with display order.
 * Implementations use {@code CarPictureDao}; {@link ImageService} and {@link StoredFileService} guard ids on create.
 */
public interface CarPictureService {
    /** Persists a car picture row referencing an existing image id. */
    CarPicture createCarPicture(final long carId, final long imageId, final int displayOrder);

    /** Persists a car gallery video row referencing an existing stored file id. */
    CarPicture createCarPictureFromVideo(final long carId, final long storedFileId, final int displayOrder);

    /** Loads one gallery row by id when present. */
    Optional<CarPicture> getCarPictureById(final long id);

    /** Metadata-only paginated gallery (no blobs loaded); backs the list endpoint. */
    Page<CarPictureSummary> findSummariesByCarPaginated(long carId, int zeroBasedPage, int pageSize);

    /** Metadata of one picture (no blobs loaded); empty when the gallery of {@code carId} does not have it. */
    Optional<CarPictureSummary> findSummaryByCarAndId(long carId, long pictureId);

    /** Cover picture id (first picture with an image, by display order) per car; cars without one are absent. */
    Map<Long, Long> findCoverPictureIdsByCarIds(Collection<Long> carIds);

    /** First gallery item by display order (cover / primary thumbnail). */
    Optional<CarPicture> findPrimaryPictureByCarId(final long carId);

    /** Photos and videos in the gallery of the car. */
    long countByCarId(long carId);

    /** Photos in the gallery of the car; a video is not one. */
    long countPhotosByCarId(long carId);

    /** Highest {@code displayOrder} in the gallery, or {@code 0} when empty. */
    int findMaxDisplayOrderByCarId(long carId);

    /** Whether the stored file is linked to a public car gallery video. */
    boolean isStoredFileInCarGallery(final long storedFileId);

    /**
     * Car ids whose galleries reference {@code imageId}; empty for non-gallery images.
     * Id-only; does not materialize gallery rows or image bytes.
     */
    List<Long> findCarIdsByImageId(final long imageId);

    /**
     * Removes a picture from the gallery of {@code carId}. Locks the car first, so two removals at once cannot
     * leave an active car without photos.
     *
     * @throws CarNotFoundException if there is no such car
     * @throws CarPictureNotFoundException if that gallery has no such picture
     * @throws CarLastPictureException if it is the only photo of an active car
     */
    void deleteCarPictureForCar(final long carId, final long pictureId);
}
