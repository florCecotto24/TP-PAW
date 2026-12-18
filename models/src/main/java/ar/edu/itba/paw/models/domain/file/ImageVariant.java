package ar.edu.itba.paw.models.domain.file;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.SequenceGenerator;
import javax.persistence.Table;

import ar.edu.itba.paw.models.domain.internal.EntityEquality;

/**
 * A reduced copy of an {@link Image} ({@link ImageSize}), generated when the image is uploaded. Kept in its own
 * table so serving a thumbnail never loads the original bytes. Deleted with its image ({@code ON DELETE CASCADE}).
 */
@Entity
@Table(name = "image_variants")
public class ImageVariant {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "image_variants_id_seq")
    @SequenceGenerator(name = "image_variants_id_seq", sequenceName = "image_variants_id_seq", allocationSize = 1)
    private long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "image_id", nullable = false)
    private Image image;

    @Enumerated(EnumType.STRING)
    @Column(name = "variant_size", nullable = false, length = 16)
    private ImageSize size;

    @Column(name = "content_type", nullable = false, length = 50)
    private String contentType;

    @Column(name = "byte_array", nullable = false)
    private byte[] data;

    /* package */ ImageVariant() {
        // JPA
    }

    private ImageVariant(final Image image, final ImageSize size, final String contentType, final byte[] data) {
        this.image = image;
        this.size = size;
        this.contentType = contentType;
        this.data = data;
    }

    public static ImageVariant of(final Image image, final ImageSize size, final String contentType, final byte[] data) {
        return new ImageVariant(image, size, contentType, data);
    }

    public long getId() {
        return id;
    }

    public ImageSize getSize() {
        return size;
    }

    public String getContentType() {
        return contentType;
    }

    public byte[] getData() {
        return data;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ImageVariant)) {
            return false;
        }
        return EntityEquality.equalsByLongId(this, getId(), ((ImageVariant) o).getId());
    }

    @Override
    public int hashCode() {
        return EntityEquality.hashByLongId(this, id);
    }
}
