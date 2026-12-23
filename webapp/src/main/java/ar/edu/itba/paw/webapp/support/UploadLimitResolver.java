package ar.edu.itba.paw.webapp.support;

import org.glassfish.jersey.media.multipart.FormDataBodyPart;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.util.media.CarGalleryMediaContentTypes;
import ar.edu.itba.paw.policy.CarGalleryUploadPolicy;
import ar.edu.itba.paw.policy.ChatAttachmentUploadPolicy;
import ar.edu.itba.paw.policy.PaymentReceiptUploadPolicy;
import ar.edu.itba.paw.policy.ProfileDocumentUploadPolicy;
import ar.edu.itba.paw.services.file.ImageService;

/** The {@link UploadLimit} of each upload, and the size of each multipart body, from the policies of the services. */
@Component
public final class UploadLimitResolver {

    /** A full {@code CarCreateForm} with every character escaped takes under 4 KiB. */
    static final int CAR_FORM_MAX_BYTES = 16 * 1024;

    static final int TEXT_FIELDS_MAX_BYTES = 16 * 1024;

    static final int PART_HEADERS_MAX_BYTES = 4 * 1024;

    private final CarGalleryUploadPolicy carGalleryUploadPolicy;
    private final ChatAttachmentUploadPolicy chatAttachmentUploadPolicy;
    private final PaymentReceiptUploadPolicy paymentReceiptUploadPolicy;
    private final ProfileDocumentUploadPolicy profileDocumentUploadPolicy;
    private final ImageService imageService;

    @Autowired
    public UploadLimitResolver(
            final CarGalleryUploadPolicy carGalleryUploadPolicy,
            final ChatAttachmentUploadPolicy chatAttachmentUploadPolicy,
            final PaymentReceiptUploadPolicy paymentReceiptUploadPolicy,
            final ProfileDocumentUploadPolicy profileDocumentUploadPolicy,
            final ImageService imageService) {
        this.carGalleryUploadPolicy = carGalleryUploadPolicy;
        this.chatAttachmentUploadPolicy = chatAttachmentUploadPolicy;
        this.paymentReceiptUploadPolicy = paymentReceiptUploadPolicy;
        this.profileDocumentUploadPolicy = profileDocumentUploadPolicy;
        this.imageService = imageService;
    }

    public long multipartMaxBytes(final MultipartUpload.Kind kind) {
        return switch (kind) {
            case CAR_PUBLISH -> multipartMaxBytes(
                    (long) carGalleryUploadPolicy.getMaxItems() * galleryItemMaxBytes()
                            + carInsurance().maxBytes()
                            + CAR_FORM_MAX_BYTES,
                    carGalleryUploadPolicy.getMaxItems() + 2);
            case CAR_PICTURE -> multipartMaxBytes(galleryItemMaxBytes(), 1);
            case CHAT_MESSAGE -> multipartMaxBytes((long) chatAttachment().maxBytes() + TEXT_FIELDS_MAX_BYTES, 2);
            case REVIEW -> multipartMaxBytes((long) image().maxBytes() + TEXT_FIELDS_MAX_BYTES, 4);
        };
    }

    public UploadLimit carForm() {
        return new UploadLimit(CAR_FORM_MAX_BYTES, MessageKeys.ERROR_PAYLOAD_TOO_LARGE, 1);
    }

    /** Profile pictures and review images. */
    public UploadLimit image() {
        return new UploadLimit(
                Math.toIntExact(imageService.getMaxImageBytes()),
                MessageKeys.IMAGE_FILE_TOO_LARGE,
                Math.toIntExact(imageService.getMaxImageMegabytesRoundedUp()));
    }

    /** Image or video limit, with the same precedence the gallery service uses to tell them apart. */
    public UploadLimit galleryMedia(final FormDataBodyPart part) {
        if (isVideo(part)) {
            return new UploadLimit(
                    carGalleryUploadPolicy.getMaxVideoBytes(),
                    MessageKeys.CAR_GALLERY_VIDEO_TOO_LARGE,
                    carGalleryUploadPolicy.getMaxVideoMegabytesRoundedUp());
        }
        return new UploadLimit(
                carGalleryUploadPolicy.getMaxImageBytes(),
                MessageKeys.IMAGE_FILE_TOO_LARGE,
                carGalleryUploadPolicy.getMaxImageMegabytesRoundedUp());
    }

    public UploadLimit paymentReceipt() {
        return receipt(MessageKeys.RESERVATION_PAYMENT_RECEIPT_TOO_LARGE);
    }

    public UploadLimit refundReceipt() {
        return receipt(MessageKeys.RESERVATION_REFUND_RECEIPT_TOO_LARGE);
    }

    public UploadLimit profileDocument() {
        return document(MessageKeys.USER_PROFILE_DOCUMENT_TOO_LARGE);
    }

    public UploadLimit carInsurance() {
        return document(MessageKeys.CAR_INSURANCE_TOO_LARGE);
    }

    public UploadLimit chatAttachment() {
        return new UploadLimit(
                chatAttachmentUploadPolicy.getMaxBytes(),
                MessageKeys.RESERVATION_CHAT_ATTACHMENT_TOO_LARGE,
                chatAttachmentUploadPolicy.getMaxMegabytesRoundedUp());
    }

    private int galleryItemMaxBytes() {
        return Math.max(carGalleryUploadPolicy.getMaxImageBytes(), carGalleryUploadPolicy.getMaxVideoBytes());
    }

    private static long multipartMaxBytes(final long contentBytes, final int parts) {
        return contentBytes + (long) parts * PART_HEADERS_MAX_BYTES;
    }

    private UploadLimit receipt(final String tooLargeMessageCode) {
        return new UploadLimit(
                paymentReceiptUploadPolicy.getMaxBytes(),
                tooLargeMessageCode,
                paymentReceiptUploadPolicy.getMaxMegabytesRoundedUp());
    }

    private UploadLimit document(final String tooLargeMessageCode) {
        return new UploadLimit(
                profileDocumentUploadPolicy.getMaxBytes(),
                tooLargeMessageCode,
                profileDocumentUploadPolicy.getMaxMegabytesRoundedUp());
    }

    private static boolean isVideo(final FormDataBodyPart part) {
        if (part == null) {
            return false;
        }
        final String contentType = part.getMediaType() == null ? null : part.getMediaType().toString();
        final String fileName =
                part.getContentDisposition() == null ? null : part.getContentDisposition().getFileName();
        return !CarGalleryMediaContentTypes.isImageContentType(contentType)
                && CarGalleryMediaContentTypes.isDeclaredVideo(contentType, fileName);
    }
}
