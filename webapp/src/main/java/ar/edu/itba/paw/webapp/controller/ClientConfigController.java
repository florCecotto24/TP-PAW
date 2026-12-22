package ar.edu.itba.paw.webapp.controller;

import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.policy.CarGalleryUploadPolicy;
import ar.edu.itba.paw.policy.ChatAttachmentUploadPolicy;
import ar.edu.itba.paw.policy.PaymentReceiptUploadPolicy;
import ar.edu.itba.paw.policy.ProfileDocumentUploadPolicy;
import ar.edu.itba.paw.policy.ReservationChatPolicy;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.properties.AppMoneyProperties;
import ar.edu.itba.paw.webapp.config.properties.AppPaginationProperties;
import ar.edu.itba.paw.webapp.config.properties.AppValidationProperties;
import ar.edu.itba.paw.webapp.dto.rest.ClientConfigDto;

/** Public SPA limits ({@code GET /api/config}, {@code openapi.yaml} {@code ClientConfig}). */
@Path("/config")
@Component
public final class ClientConfigController {

    private final AppValidationProperties appValidationProperties;
    private final AppMoneyProperties appMoneyProperties;
    private final ReservationTimingPolicy reservationTimingPolicy;
    private final CarGalleryUploadPolicy carGalleryUploadPolicy;
    private final ChatAttachmentUploadPolicy chatAttachmentUploadPolicy;
    private final ReservationChatPolicy reservationChatPolicy;
    private final AppPaginationProperties appPaginationProperties;
    private final PaymentReceiptUploadPolicy paymentReceiptUploadPolicy;
    private final ProfileDocumentUploadPolicy profileDocumentUploadPolicy;
    private final String supportEmail;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public ClientConfigController(
            final AppValidationProperties appValidationProperties,
            final AppMoneyProperties appMoneyProperties,
            final ReservationTimingPolicy reservationTimingPolicy,
            final CarGalleryUploadPolicy carGalleryUploadPolicy,
            final ChatAttachmentUploadPolicy chatAttachmentUploadPolicy,
            final ReservationChatPolicy reservationChatPolicy,
            final AppPaginationProperties appPaginationProperties,
            final PaymentReceiptUploadPolicy paymentReceiptUploadPolicy,
            final ProfileDocumentUploadPolicy profileDocumentUploadPolicy,
            @Value("${app.support.email}") final String supportEmail) {
        this.appValidationProperties = appValidationProperties;
        this.appMoneyProperties = appMoneyProperties;
        this.reservationTimingPolicy = reservationTimingPolicy;
        this.carGalleryUploadPolicy = carGalleryUploadPolicy;
        this.chatAttachmentUploadPolicy = chatAttachmentUploadPolicy;
        this.reservationChatPolicy = reservationChatPolicy;
        this.appPaginationProperties = appPaginationProperties;
        this.paymentReceiptUploadPolicy = paymentReceiptUploadPolicy;
        this.profileDocumentUploadPolicy = profileDocumentUploadPolicy;
        this.supportEmail = supportEmail;
    }

    @GET
    @Produces(VndMediaType.CLIENT_CONFIG_V1_JSON)
    public Response config() {
        final String selfUri = uriInfo.getBaseUriBuilder().path("config").build().toString();
        return Response.ok(ClientConfigDto.from(
                appValidationProperties,
                appMoneyProperties,
                reservationTimingPolicy,
                carGalleryUploadPolicy,
                chatAttachmentUploadPolicy,
                reservationChatPolicy,
                appPaginationProperties,
                paymentReceiptUploadPolicy,
                profileDocumentUploadPolicy,
                supportEmail,
                selfUri)).build();
    }
}
