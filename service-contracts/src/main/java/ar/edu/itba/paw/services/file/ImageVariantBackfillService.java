package ar.edu.itba.paw.services.file;

/** Builds the reduced copies of the images stored before uploads built them. */
public interface ImageVariantBackfillService {

    /**
     * Goes through every image whose copies were never built, one transaction per image, so one bad image
     * does not stop the rest; it is retried on the next run.
     *
     * @return how many images were checked
     */
    int backfillMissingVariants();
}
