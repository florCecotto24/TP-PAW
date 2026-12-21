package ar.edu.itba.paw.services.file;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

/**
 * Reads the ids of unchecked images a batch at a time ({@code app.image.variant-backfill-batch-size}) and
 * builds the copies of each through {@link ImageService#buildMissingVariants}, which loads one original at a
 * time.
 */
@Service
public class ImageVariantBackfillServiceImpl implements ImageVariantBackfillService {

    static final String PROPERTY_BATCH_SIZE = "app.image.variant-backfill-batch-size";
    private static final int DEFAULT_BATCH_SIZE = 20;

    private static final Logger LOGGER = LoggerFactory.getLogger(ImageVariantBackfillServiceImpl.class);

    private final ImageService imageService;
    private final int batchSize;

    @Autowired
    public ImageVariantBackfillServiceImpl(final ImageService imageService, final Environment environment) {
        this.imageService = imageService;
        this.batchSize = Math.max(1, environment.getProperty(PROPERTY_BATCH_SIZE, Integer.class, DEFAULT_BATCH_SIZE));
    }

    /**
     * Deliberately NOT {@code @Transactional}: each image commits in its own transaction through
     * {@link ImageService#buildMissingVariants}, so the run never holds more than one original in memory and a
     * failure leaves the images already done committed.
     */
    @Override
    public int backfillMissingVariants() {
        long afterId = Long.MIN_VALUE;
        int checked = 0;
        while (true) {
            final List<Long> imageIds = imageService.findImageIdsWithUncheckedVariantsAfter(afterId, batchSize);
            for (final Long imageId : imageIds) {
                try {
                    imageService.buildMissingVariants(imageId);
                    checked++;
                } catch (final RuntimeException e) {
                    LOGGER.atWarn().setCause(e).addArgument(imageId)
                            .log("Could not build the copies of an image (image id={}); retried on the next run");
                }
            }
            if (imageIds.size() < batchSize) {
                return checked;
            }
            afterId = imageIds.get(imageIds.size() - 1);
        }
    }
}
