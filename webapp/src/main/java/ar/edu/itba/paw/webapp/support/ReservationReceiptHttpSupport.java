package ar.edu.itba.paw.webapp.support;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;

import javax.ws.rs.NotFoundException;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/**
 * Shared HTTP binding for reservation payment / refund receipt download and upload.
 */
@Component
public final class ReservationReceiptHttpSupport {

    private final ReservationService reservationService;
    private final CurrentUserResolver currentUserResolver;
    private final BinaryPayloadSupport binaryPayloadSupport;
    private final UploadLimitResolver uploadLimitResolver;
    private final ReservationResourceAccess reservationResourceAccess;

    @Autowired
    public ReservationReceiptHttpSupport(
            final ReservationService reservationService,
            final CurrentUserResolver currentUserResolver,
            final BinaryPayloadSupport binaryPayloadSupport,
            final UploadLimitResolver uploadLimitResolver,
            final ReservationResourceAccess reservationResourceAccess) {
        this.reservationService = reservationService;
        this.currentUserResolver = currentUserResolver;
        this.binaryPayloadSupport = binaryPayloadSupport;
        this.uploadLimitResolver = uploadLimitResolver;
        this.reservationResourceAccess = reservationResourceAccess;
    }

    public Response downloadPayment(final long reservationId, final Request request) {
        return download(
                reservationId,
                request,
                reservationService::findPaymentReceiptContentForAdmin,
                reservationService::findPaymentReceiptContentForParticipant);
    }

    public Response downloadRefund(final long reservationId, final Request request) {
        return download(
                reservationId,
                request,
                reservationService::findRefundReceiptContentForAdmin,
                reservationService::findRefundReceiptContentForParticipant);
    }

    public Response uploadPayment(
            final long reservationId, final InputStream body, final HttpHeaders httpHeaders, final UriInfo uriInfo)
            throws IOException {
        return upload(
                reservationId, body, httpHeaders, uploadLimitResolver.paymentReceipt(), "payment-receipt",
                reservationService::attachPaymentReceipt,
                RestUriUtils.reservationPaymentReceiptUri(uriInfo, reservationId));
    }

    public Response uploadRefund(
            final long reservationId, final InputStream body, final HttpHeaders httpHeaders, final UriInfo uriInfo)
            throws IOException {
        return upload(
                reservationId, body, httpHeaders, uploadLimitResolver.refundReceipt(), "refund-receipt",
                reservationService::attachRefundReceiptByOwner,
                RestUriUtils.reservationRefundReceiptUri(uriInfo, reservationId));
    }

    private Response download(
            final long reservationId,
            final Request request,
            final Function<Long, Optional<BinaryContent>> forAdmin,
            final BiFunction<Long, Long, Optional<BinaryContent>> forParticipant) {
        final Optional<BinaryContent> content;
        if (reservationResourceAccess.isAdmin()) {
            content = forAdmin.apply(reservationId);
        } else {
            final RydenUserDetails viewer = currentUserResolver.requirePrincipal();
            content = forParticipant.apply(viewer.getUserId(), reservationId);
        }
        return content.map(c -> CacheableBinaryResponses.sensitive(request, c, c.getFileName()))
                .orElseThrow(NotFoundException::new);
    }

    @FunctionalInterface
    private interface ReceiptAttach {
        /** Returns true when the reservation had no receipt before. */
        boolean attach(long userId, long reservationId, String filename, String contentType, byte[] bytes);
    }

    private Response upload(
            final long reservationId,
            final InputStream body,
            final HttpHeaders httpHeaders,
            final UploadLimit limit,
            final String defaultFilename,
            final ReceiptAttach attach,
            final URI receiptUri) throws IOException {
        final RydenUserDetails viewer = currentUserResolver.requirePrincipal();
        final byte[] bytes = binaryPayloadSupport.readValidatedBody(body, limit);
        final String contentType = httpHeaders.getMediaType() != null
                ? httpHeaders.getMediaType().toString()
                : MediaType.APPLICATION_OCTET_STREAM;
        // The receipt is downloaded under this name, so it carries the extension of its type.
        final String filename = BinaryContentResponses.fallbackFileName(defaultFilename, contentType);
        final boolean created = attach.attach(viewer.getUserId(), reservationId, filename, contentType, bytes);
        return BinaryContentResponses.stored(created, receiptUri);
    }
}
