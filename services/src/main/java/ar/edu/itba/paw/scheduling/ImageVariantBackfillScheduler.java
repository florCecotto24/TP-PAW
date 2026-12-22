package ar.edu.itba.paw.scheduling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.services.file.ImageVariantBackfillService;

/**
 * Builds the reduced copies of the images stored before uploads built them (cron from
 * {@code app.scheduler.image-variants.cron}). Once every image is checked a run reads one empty page.
 */
@Component
public final class ImageVariantBackfillScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ImageVariantBackfillScheduler.class);

    private final ImageVariantBackfillService imageVariantBackfillService;

    @Autowired
    public ImageVariantBackfillScheduler(final ImageVariantBackfillService imageVariantBackfillService) {
        this.imageVariantBackfillService = imageVariantBackfillService;
    }

    @Scheduled(
            cron = "${app.scheduler.image-variants.cron:0 45 * * * ?}",
            zone = "${app.scheduler.image-variants.zone:${app.scheduler.default-zone}}")
    public void backfillMissingVariants() {
        try {
            final int checked = imageVariantBackfillService.backfillMissingVariants();
            LOGGER.atInfo().addArgument(checked).log("Image variant backfill: checked {} image(s)");
        } catch (final RuntimeException e) {
            LOGGER.atError().setCause(e).log("Image variant backfill failed");
        }
    }
}
