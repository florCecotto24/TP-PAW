package ar.edu.itba.paw.policy;

import org.springframework.core.env.Environment;

import ar.edu.itba.paw.util.UploadBinaryMegabyte;

/** The size limit of one kind of upload, read in megabytes from {@code application.properties}. */
abstract class AbstractFileSizePolicy {

    private final int maxBytes;
    private final long bytesPerBinaryMegabyte;

    AbstractFileSizePolicy(final Environment environment, final String megabytesProperty, final long defaultMegabytes) {
        this.bytesPerBinaryMegabyte = UploadBinaryMegabyte.bytesPerBinaryMegabyte(environment);
        final long raw = UploadBinaryMegabyte.maxBytesFromConfiguredMegabytes(
                environment, megabytesProperty, defaultMegabytes);
        if (raw <= 0 || raw > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(megabytesProperty + " resolved to invalid byte count: " + raw);
        }
        this.maxBytes = (int) raw;
    }

    public int getMaxBytes() {
        return maxBytes;
    }

    public int getMaxMegabytesRoundedUp() {
        return (int) ((maxBytes + bytesPerBinaryMegabyte - 1) / bytesPerBinaryMegabyte);
    }
}
