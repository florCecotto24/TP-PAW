package ar.edu.itba.paw.models.dto.file;

import java.util.Objects;

/**
 * Inline bytes plus the metadata an HTTP download endpoint needs (filename, content type).
 *
 * Returned by the file-byte service helpers so controllers can build the {@code Response}
 * from a detached value object. Keeps the JPA entity ({@link ar.edu.itba.paw.models.domain.file.Image}
 * / {@link ar.edu.itba.paw.models.domain.file.StoredFile}) inside the persistence + service layers,
 * where the {@code byte_array} access lives, instead of leaking it across HTTP code.
 *
 * Filename is optional — only {@link ar.edu.itba.paw.models.domain.file.StoredFile} rows carry one;
 * the {@code name} of an {@link ar.edu.itba.paw.models.domain.file.Image} is not sent as a download header.
 */
public final class BinaryContent {

    private final byte[] bytes;
    private final String contentType;
    private final String fileName;

    public BinaryContent(final byte[] bytes, final String contentType, final String fileName) {
        this.bytes = Objects.requireNonNull(bytes, "bytes");
        this.contentType = contentType;
        this.fileName = fileName;
    }

    /**
     * Returns the backing buffer directly (not a defensive copy): download payloads are large and
     * this value flows straight into the HTTP response. Callers must treat the array as read-only.
     */
    public byte[] getBytes() {
        return bytes;
    }

    public String getContentType() {
        return contentType;
    }

    public String getFileName() {
        return fileName;
    }

    public int getSize() {
        return bytes.length;
    }
}
