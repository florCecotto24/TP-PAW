package ar.edu.itba.paw.models.domain.file;

import java.time.OffsetDateTime;
import java.util.Locale;

import javax.persistence.Basic;
import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.SequenceGenerator;
import javax.persistence.Table;

import ar.edu.itba.paw.models.domain.internal.EntityEquality;
import ar.edu.itba.paw.models.domain.user.User;

/** User-uploaded binary blob with filename, MIME type, and creation timestamp. */
@Entity
@Table(name = "stored_files")
public class StoredFile {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "stored_files_id_seq")
    @SequenceGenerator(name = "stored_files_id_seq", sequenceName = "stored_files_id_seq", allocationSize = 1)
    private long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "uploader_user_id", nullable = false)
    private User uploader;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    /**
     * Marked LAZY so navigations that only need metadata (filename, content type, uploader)
     * do not pull the full byte array. Requires Hibernate bytecode enhancement to actually defer
     * the load; without enhancement Hibernate ignores the {@code LAZY} flag and the column is
     * still loaded eagerly. The annotation stays so it takes effect as soon as enhancement is on.
     */
    @Basic(fetch = FetchType.LAZY)
    @Column(name = "byte_array", nullable = false)
    private byte[] data;

    /** Byte length of {@link #data}; kept denormalized so list/poll paths need not load the blob. */
    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    /* package */ StoredFile() {
        // For Hibernate
    }

    /* package */ StoredFile(
            final long id,
            final User uploader,
            final String fileName,
            final String contentType,
            final byte[] data,
            final OffsetDateTime createdAt) {
        this.id = id;
        this.uploader = uploader;
        this.fileName = fileName;
        this.contentType = contentType;
        this.data = data;
        this.sizeBytes = data == null ? 0L : data.length;
        this.createdAt = createdAt;
    }

    public static StoredFile forUpload(
            final User uploader,
            final String fileName,
            final String contentType,
            final byte[] data,
            final OffsetDateTime createdAt) {
        return new StoredFile(0L, uploader, fileName, contentType, data, createdAt);
    }

    /** Rehydrates a persisted row (tests and in-memory fixtures). */
    public static StoredFile identified(
            final long id,
            final User uploader,
            final String fileName,
            final String contentType,
            final byte[] data,
            final OffsetDateTime createdAt) {
        return new StoredFile(id, uploader, fileName, contentType, data, createdAt);
    }

    public long getId() {
        return id;
    }

    public User getUploader() {
        return uploader;
    }

    /** Convenience accessor — returns {@code uploader.getId()}. */
    public long getUploaderUserId() {
        return uploader.getId();
    }

    public String getFileName() {
        return fileName;
    }

    public String getContentType() {
        return contentType;
    }

    /**
     * Returns the backing blob buffer directly (not a defensive copy): file payloads are large and
     * this value flows straight into download responses. Callers must treat the array as read-only.
     */
    public byte[] getData() {
        return data;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public static boolean isAllowedPaymentReceiptContentType(final String contentType) {
        if (contentType == null) {
            return false;
        }
        final String t = contentType.trim().toLowerCase(Locale.ROOT);
        final int semi = t.indexOf(';');
        final String bare = semi < 0 ? t : t.substring(0, semi).trim();
        return Image.isImageContentType(bare) || "application/pdf".equals(bare);
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof StoredFile)) {
            return false;
        }
        return EntityEquality.equalsByLongId(getId(), ((StoredFile) o).getId());
    }

    @Override
    public int hashCode() {
        return EntityEquality.hashByLongId(getId());
    }
}
