package ar.edu.itba.paw.persistence.car;

import ar.edu.itba.paw.models.domain.car.CarPicture;
import ar.edu.itba.paw.models.dto.car.CarPictureSummary;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Join rows between cars and gallery media (photos or videos) with display order. */
public interface CarPictureDao {

    CarPicture createCarPicture(final long carId, final long imageId, final int displayOrder);

    CarPicture createCarPictureFromVideo(final long carId, final long storedFileId, final int displayOrder);

    Optional<CarPicture> getCarPictureById(final long id);

    long countByCarId(long carId);

    /** Pictures of the car that are photos, not videos. */
    long countPhotosByCarId(long carId);

    /**
     * Photo counts of several cars in one query. A car with no photos is absent from the map.
     */
    Map<Long, Long> countPhotosByCarIds(Collection<Long> carIds);

    /**
     * Metadata-only projection of a gallery page (no blobs materialized). Used by the paginated list
     * endpoint, which only needs id/order/content-type. The bytes are served separately per picture.
     */
    List<CarPictureSummary> findSummariesByCarIdOrderByDisplayOrderAsc(long carId, int offset, int limit);

    /** The same projection for one picture; empty when the gallery of {@code carId} does not have it. */
    Optional<CarPictureSummary> findSummaryByCarIdAndId(long carId, long pictureId);

    Optional<Integer> findMaxDisplayOrderByCarId(long carId);

    /**
     * Cover picture id (the picture with the lowest {@code displayOrder} that has an image) for each
     * given car. Cars without any picture are absent from the returned map.
     */
    Map<Long, Long> findCoverPictureIdsByCarIds(Collection<Long> carIds);

    /** Deletes a gallery row by primary key when present. */
    void deleteCarPicture(long id);
}
