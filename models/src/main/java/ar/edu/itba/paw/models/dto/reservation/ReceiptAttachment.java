package ar.edu.itba.paw.models.dto.reservation;

import java.util.Optional;

/**
 * What storing a receipt on a reservation did: nothing (the reservation does not take one), a first
 * receipt, or a new file in place of an earlier one, which the caller then deletes.
 */
public final class ReceiptAttachment {

    private static final ReceiptAttachment REJECTED = new ReceiptAttachment(false, null);
    private static final ReceiptAttachment CREATED = new ReceiptAttachment(true, null);

    private final boolean attached;
    private final Long replacedFileId;

    private ReceiptAttachment(final boolean attached, final Long replacedFileId) {
        this.attached = attached;
        this.replacedFileId = replacedFileId;
    }

    public static ReceiptAttachment rejected() {
        return REJECTED;
    }

    public static ReceiptAttachment created() {
        return CREATED;
    }

    public static ReceiptAttachment replacing(final long previousFileId) {
        return new ReceiptAttachment(true, previousFileId);
    }

    public boolean isAttached() {
        return attached;
    }

    /** True when the reservation had no receipt before this one. */
    public boolean isCreated() {
        return attached && replacedFileId == null;
    }

    public Optional<Long> getReplacedFileId() {
        return Optional.ofNullable(replacedFileId);
    }
}
