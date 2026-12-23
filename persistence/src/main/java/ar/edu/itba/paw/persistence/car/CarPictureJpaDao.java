package ar.edu.itba.paw.persistence.car;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarPicture;
import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.dto.car.CarPictureSummary;
import ar.edu.itba.paw.persistence.support.NativeRows;

@Transactional(readOnly = true)
@Repository
public class CarPictureJpaDao implements CarPictureDao {

    private static final String SELECT_SUMMARY =
            "SELECT cp.id, cp.car_id, cp.display_order, img.content_type AS image_content_type, sf.content_type AS stored_file_content_type "
                    + "FROM car_pictures cp "
                    + "LEFT JOIN images img ON img.id = cp.image_id "
                    + "LEFT JOIN stored_files sf ON sf.id = cp.stored_file_id ";

    @PersistenceContext
    private EntityManager em;

    private final Clock clock;

    @Autowired
    public CarPictureJpaDao(final Clock clock) {
        this.clock = clock;
    }

    @Override
    @Transactional
    public CarPicture createCarPicture(final long carId, final long imageId, final int displayOrder) {
        final Car carRef = em.getReference(Car.class, carId);
        final Image imageRef = em.getReference(Image.class, imageId);
        final OffsetDateTime now = OffsetDateTime.now(clock);
        final CarPicture picture = CarPicture.forImage(carRef, imageRef, displayOrder, now, now);
        em.persist(picture);
        return picture;
    }

    @Override
    @Transactional
    public CarPicture createCarPictureFromVideo(
            final long carId, final long storedFileId, final int displayOrder) {
        final Car carRef = em.getReference(Car.class, carId);
        final StoredFile storedFileRef = em.getReference(StoredFile.class, storedFileId);
        final OffsetDateTime now = OffsetDateTime.now(clock);
        final CarPicture picture = CarPicture.forVideo(carRef, storedFileRef, displayOrder, now, now);
        em.persist(picture);
        return picture;
    }

    @Override
    public Optional<CarPicture> getCarPictureById(final long id) {
        return Optional.ofNullable(em.find(CarPicture.class, id));
    }

    @Override
    public long countByCarId(final long carId) {
        final Long count = em.createQuery(
                        "SELECT COUNT(cp) FROM CarPicture cp WHERE cp.car.id = :carId", Long.class)
                .setParameter("carId", carId)
                .getSingleResult();
        return count != null ? count : 0L;
    }

    @Override
    public long countPhotosByCarId(final long carId) {
        return em.createQuery(
                        "SELECT COUNT(cp) FROM CarPicture cp WHERE cp.car.id = :carId AND cp.image IS NOT NULL",
                        Long.class)
                .setParameter("carId", carId)
                .getSingleResult();
    }

    @Override
    public Map<Long, Long> countPhotosByCarIds(final Collection<Long> carIds) {
        if (carIds == null || carIds.isEmpty()) {
            return Map.of();
        }
        final List<CarPicture> pictures = em.createQuery(
                        "FROM CarPicture cp WHERE cp.car.id IN :carIds AND cp.image IS NOT NULL",
                        CarPicture.class)
                .setParameter("carIds", carIds)
                .getResultList();
        final Map<Long, Long> counts = new HashMap<>();
        for (final CarPicture picture : pictures) {
            counts.merge(picture.getCarId(), 1L, Long::sum);
        }
        return counts;
    }

    @Override
    public List<CarPictureSummary> findSummariesByCarIdOrderByDisplayOrderAsc(
            final long carId, final int offset, final int limit) {
        // Native page of scalar columns only — image/stored-file byte[] blobs stay out of memory.
        final int safeOffset = Math.max(0, offset);
        final int safeLimit = Math.max(1, limit);
        final List<Object[]> rows = NativeRows.of(em.createNativeQuery(
                        SELECT_SUMMARY
                                + "WHERE cp.car_id = :carId "
                                + "ORDER BY cp.display_order ASC, cp.id ASC "
                                + "LIMIT :limit OFFSET :offset")
                .setParameter("carId", carId)
                .setParameter("limit", safeLimit)
                .setParameter("offset", safeOffset));
        return rows.stream().map(CarPictureJpaDao::toSummary).collect(Collectors.toList());
    }

    @Override
    public Optional<CarPictureSummary> findSummaryByCarIdAndId(final long carId, final long pictureId) {
        final List<Object[]> rows = NativeRows.of(em.createNativeQuery(
                        SELECT_SUMMARY + "WHERE cp.id = :pictureId AND cp.car_id = :carId")
                .setParameter("pictureId", pictureId)
                .setParameter("carId", carId));
        return rows.stream().map(CarPictureJpaDao::toSummary).findFirst();
    }

    private static CarPictureSummary toSummary(final Object[] row) {
        return new CarPictureSummary(
                ((Number) row[0]).longValue(),
                ((Number) row[1]).longValue(),
                ((Number) row[2]).intValue(),
                (String) row[3],
                (String) row[4]);
    }

    @Override
    public Optional<Integer> findMaxDisplayOrderByCarId(final long carId) {
        return em.createQuery(
                        "FROM CarPicture cp WHERE cp.car.id = :carId",
                        CarPicture.class)
                .setParameter("carId", carId)
                .getResultList()
                .stream()
                .map(CarPicture::getDisplayOrder)
                .max(Integer::compareTo);
    }

    @Override
    public Map<Long, Long> findCoverPictureIdsByCarIds(final Collection<Long> carIds) {
        return CarCoverPictures.byCarIds(em, carIds);
    }

    @Override
    @Transactional
    public void deleteCarPicture(final long id) {
        final CarPicture picture = em.find(CarPicture.class, id);
        if (picture != null) {
            em.remove(picture);
        }
    }
}
