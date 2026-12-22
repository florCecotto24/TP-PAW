package ar.edu.itba.paw.webapp.support;

import java.io.IOException;
import java.io.InputStream;

import javax.ws.rs.NotFoundException;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/**
 * HTTP binding for {@code /cars/{id}/insurance}: download, upload, clear.
 */
@Component
public final class CarInsuranceHttpSupport {

    private final CarService carService;
    private final BinaryPayloadSupport binaryPayloadSupport;
    private final UploadLimits uploadLimits;

    @Autowired
    public CarInsuranceHttpSupport(
            final CarService carService,
            final BinaryPayloadSupport binaryPayloadSupport,
            final UploadLimits uploadLimits) {
        this.carService = carService;
        this.binaryPayloadSupport = binaryPayloadSupport;
        this.uploadLimits = uploadLimits;
    }

    public Response download(final long carId) {
        return carService.findCarInsuranceDocument(carId)
                .map(this::sensitiveBinary)
                .orElseThrow(NotFoundException::new);
    }

    /** {@code 201} when the car had no document, {@code 204} when it replaced one. */
    public Response upload(
            final long carId,
            final InputStream body,
            final RydenUserDetails viewer,
            final HttpHeaders httpHeaders,
            final UriInfo uriInfo) throws IOException {
        final byte[] bytes = binaryPayloadSupport.readValidatedBody(body, uploadLimits.carInsurance());
        final String contentType = httpHeaders.getMediaType() != null
                ? httpHeaders.getMediaType().toString()
                : MediaType.APPLICATION_OCTET_STREAM;
        final boolean created = carService.uploadValidatedCarInsuranceDocument(
                viewer.getUserId(), carId, resolveUploadFileName(httpHeaders, contentType), contentType, bytes);
        return BinaryContentResponses.stored(created, RestUriUtils.carInsuranceUri(uriInfo, carId));
    }

    public Response delete(final long carId, final RydenUserDetails viewer) {
        carService.clearCarInsuranceDocument(viewer.getUserId(), carId);
        return Response.noContent().build();
    }

    private Response sensitiveBinary(final BinaryContent content) {
        final String name = content.getFileName() == null || content.getFileName().isBlank()
                ? BinaryContentResponses.fallbackFileName("insurance", content.getContentType())
                : content.getFileName();
        return CacheableBinaryResponses.sensitive(content, name);
    }

    private static String resolveUploadFileName(final HttpHeaders httpHeaders, final String contentType) {
        final String custom = httpHeaders.getHeaderString("X-Ryden-Filename");
        if (custom != null && !custom.isBlank()) {
            return custom.trim();
        }
        return BinaryContentResponses.fallbackFileName("insurance", contentType);
    }
}
