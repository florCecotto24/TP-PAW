package ar.edu.itba.paw.services.file;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.dto.file.BinaryContent;

class ImageVariantBackfillServiceImplTest {

    private static final long BROKEN_IMAGE_ID = 2L;

    @Test
    void testAnImageThatFailsIsLeftUncheckedAndTheRestAreChecked() {
        // 1.Arrange
        final InMemoryImages images = new InMemoryImages(List.of(1L, BROKEN_IMAGE_ID, 3L, 4L, 5L));
        final ImageVariantBackfillServiceImpl backfill = new ImageVariantBackfillServiceImpl(images, batchSizeOf(2));

        // 2.Act
        backfill.backfillMissingVariants();

        // 3.Assert
        Assertions.assertEquals(new TreeSet<>(List.of(BROKEN_IMAGE_ID)), images.unchecked);
    }

    @Test
    void testTheRunCountsTheImagesItChecked() {
        // 1.Arrange
        final InMemoryImages images = new InMemoryImages(List.of(1L, BROKEN_IMAGE_ID, 3L, 4L, 5L));
        final ImageVariantBackfillServiceImpl backfill = new ImageVariantBackfillServiceImpl(images, batchSizeOf(2));

        // 2.Act
        final int checked = backfill.backfillMissingVariants();

        // 3.Assert
        Assertions.assertEquals(4, checked);
    }

    private static StandardEnvironment batchSizeOf(final int size) {
        final StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource(
                "test", Map.of(ImageVariantBackfillServiceImpl.PROPERTY_BATCH_SIZE, size)));
        return environment;
    }

    /** The unchecked images of a store; building the copies of {@link #BROKEN_IMAGE_ID} fails. */
    private static final class InMemoryImages implements ImageService {

        private final TreeSet<Long> unchecked;

        InMemoryImages(final List<Long> ids) {
            this.unchecked = new TreeSet<>(ids);
        }

        @Override
        public List<Long> findImageIdsWithUncheckedVariantsAfter(final long afterId, final int limit) {
            return unchecked.tailSet(afterId, false).stream().limit(limit).collect(Collectors.toList());
        }

        @Override
        public void buildMissingVariants(final long imageId) {
            if (imageId == BROKEN_IMAGE_ID) {
                throw new IllegalStateException("broken image");
            }
            unchecked.remove(imageId);
        }

        @Override
        public Image createImage(final String name, final String contentType, final byte[] data) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Image> getImageById(final long id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<BinaryContent> getImageContent(final long id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<BinaryContent> getImageContent(final long id, final ImageSize size) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void deleteImage(final long id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long getMaxImageBytes() {
            throw new UnsupportedOperationException();
        }

        @Override
        public long getMaxImageMegabytesRoundedUp() {
            throw new UnsupportedOperationException();
        }
    }
}
