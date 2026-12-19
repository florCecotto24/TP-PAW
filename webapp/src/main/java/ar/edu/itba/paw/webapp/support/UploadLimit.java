package ar.edu.itba.paw.webapp.support;

/**
 * The most bytes an endpoint reads of one file, and the message that answers a bigger one.
 *
 * @param maxMegabytes the argument of the message: the same limit in megabytes, rounded up
 */
public record UploadLimit(int maxBytes, String tooLargeMessageCode, int maxMegabytes) {
}
