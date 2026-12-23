package ar.edu.itba.paw.persistence.file;

import java.util.List;
import java.util.Optional;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.domain.file.ImageVariant;
import ar.edu.itba.paw.persistence.file.ImageDao;
import ar.edu.itba.paw.persistence.support.NativeRows;

@Transactional(readOnly = true)
@Repository
public class ImageJpaDao implements ImageDao {

    @PersistenceContext
    private EntityManager em;

    @Override
    @Transactional
    public Image createImage(final String name, final String contentType, final byte[] data) {
        final Image image = Image.forUpload(name, contentType, data);
        em.persist(image);
        return image;
    }

    @Override
    public Optional<Image> getImageById(final long id) {
        return Optional.ofNullable(em.find(Image.class, id));
    }

    @Override
    @Transactional
    public void deleteImage(final long id) {
        final Image image = em.find(Image.class, id);
        if (image != null) {
            em.remove(image);
        }
    }

    @Override
    @Transactional
    public ImageVariant createVariant(
            final long imageId, final ImageSize size, final String contentType, final byte[] data) {
        final ImageVariant variant = ImageVariant.of(em.getReference(Image.class, imageId), size, contentType, data);
        em.persist(variant);
        return variant;
    }

    @Override
    public Optional<ImageVariant> findVariant(final long imageId, final ImageSize size) {
        return em.createQuery(
                        "FROM ImageVariant v WHERE v.image.id = :imageId AND v.size = :size", ImageVariant.class)
                .setParameter("imageId", imageId)
                .setParameter("size", size)
                .getResultList()
                .stream()
                .findFirst();
    }

    @Override
    public List<Long> findImageIdsWithUncheckedVariantsAfter(final long afterId, final int limit) {
        return NativeRows.numbers(em.createNativeQuery(
                        "SELECT i.id FROM images i "
                                + "WHERE i.variants_checked = FALSE AND i.id > :afterId "
                                + "ORDER BY i.id ASC LIMIT :limit")
                .setParameter("afterId", afterId)
                .setParameter("limit", Math.max(1, limit)))
                .stream()
                .map(Number::longValue)
                .toList();
    }

    @Override
    @Transactional
    public void markVariantsChecked(final long imageId) {
        final Image image = em.find(Image.class, imageId);
        if (image != null) {
            image.markVariantsChecked();
        }
    }
}
