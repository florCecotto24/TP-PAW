package ar.edu.itba.paw.webapp.support;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import javax.ws.rs.BadRequestException;
import javax.ws.rs.NotSupportedException;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.glassfish.jersey.media.multipart.FormDataBodyPart;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.dto.GalleryMediaUpload;
import ar.edu.itba.paw.dto.PublishCarRequest;
import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.models.dto.car.CarWithCover;
import ar.edu.itba.paw.policy.CarGalleryUploadPolicy;
import ar.edu.itba.paw.services.car.CarPublishingService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.CarPrivateDto;
import ar.edu.itba.paw.webapp.form.car.CarCreateForm;
import ar.edu.itba.paw.webapp.util.RestUriUtils;
import ar.edu.itba.paw.webapp.validation.ValidationGroups;

/**
 * HTTP binding for {@code POST /cars}: multipart publish, validation, and Location.
 * Keeps {@code CarController} free of stream/multipart plumbing.
 */
@Component
public final class CarPublishSupport {

    private static final MediaType CAR_CREATE = MediaType.valueOf(VndMediaType.CAR_CREATE_V1_JSON);

    private final CarPublishingService carPublishingService;
    private final CarCreateRequestSupport carCreateRequestSupport;
    private final FormValidationSupport formValidationSupport;
    private final BinaryPayloadSupport binaryPayloadSupport;
    private final UploadLimitResolver uploadLimitResolver;
    private final ObjectMapper objectMapper;
    private final CarGalleryUploadPolicy carGalleryUploadPolicy;

    @Autowired
    public CarPublishSupport(
            final CarPublishingService carPublishingService,
            final CarCreateRequestSupport carCreateRequestSupport,
            final FormValidationSupport formValidationSupport,
            final BinaryPayloadSupport binaryPayloadSupport,
            final UploadLimitResolver uploadLimitResolver,
            final ObjectMapper objectMapper,
            final CarGalleryUploadPolicy carGalleryUploadPolicy) {
        this.carPublishingService = carPublishingService;
        this.carCreateRequestSupport = carCreateRequestSupport;
        this.formValidationSupport = formValidationSupport;
        this.binaryPayloadSupport = binaryPayloadSupport;
        this.uploadLimitResolver = uploadLimitResolver;
        this.objectMapper = objectMapper;
        this.carGalleryUploadPolicy = carGalleryUploadPolicy;
    }

    public Response publish(
            final long ownerId,
            final FormDataBodyPart carPart,
            final List<FormDataBodyPart> pictureParts,
            final FormDataBodyPart insurancePart,
            final UriInfo uriInfo) throws IOException {
        requireCarCreateType(carPart);
        final OptionalInsurance insurance = readOptionalInsurance(insurancePart);
        final CarCreateForm form = readCarCreateForm(carPart);
        final List<GalleryMediaUpload> galleryUploads = readGalleryUploads(pictureParts);
        formValidationSupport.validate(form, ValidationGroups.OnPublishCar.class);

        final PublishCarRequest fullRequest = carCreateRequestSupport.toPublishRequest(
                form, galleryUploads, insurance.fileName, insurance.contentType, insurance.bytes);

        final CarWithCover published = carPublishingService.publishCar(ownerId, fullRequest);
        final URI location = RestUriUtils.carUri(uriInfo, published.car().getId());
        return Response.created(location)
                .entity(CarPrivateDto.from(published.car(), published.coverPictureId(), uriInfo))
                .type(VndMediaType.CAR_PRIVATE_V1_JSON)
                .build();
    }

    /** {@code @Consumes} only looks at the type of the whole request; a missing part is an empty body, a 400. */
    private static void requireCarCreateType(final FormDataBodyPart carPart) {
        if (carPart != null && !CAR_CREATE.isCompatible(carPart.getMediaType())) {
            throw new NotSupportedException();
        }
    }

    private CarCreateForm readCarCreateForm(final FormDataBodyPart carPart) throws IOException {
        final InputStream body = carPart == null ? null : carPart.getEntityAs(InputStream.class);
        final byte[] carJson = binaryPayloadSupport.readValidatedBody(body, uploadLimitResolver.carForm());
        final CarCreateForm form = objectMapper.readValue(carJson, CarCreateForm.class);
        if (form == null) {
            throw new BadRequestException(MessageKeys.ERROR_MALFORMED_JSON);
        }
        return form;
    }

    private List<GalleryMediaUpload> readGalleryUploads(final List<FormDataBodyPart> pictureParts)
            throws IOException {
        if (pictureParts == null || pictureParts.isEmpty()) {
            return List.of();
        }
        final int maxItems = carGalleryUploadPolicy.getMaxItems();
        if (pictureParts.size() > maxItems) {
            throw new CarValidationException(MessageKeys.CAR_GALLERY_TOO_MANY_ITEMS, maxItems);
        }
        final List<GalleryMediaUpload> uploads = new ArrayList<>();
        for (final FormDataBodyPart part : pictureParts) {
            if (part == null) {
                continue;
            }
            final InputStream stream = part.getEntityAs(InputStream.class);
            if (stream == null) {
                continue;
            }
            final byte[] bytes = binaryPayloadSupport.readBounded(stream, uploadLimitResolver.galleryMedia(part));
            if (bytes.length == 0) {
                continue;
            }
            final String filename = part.getContentDisposition() != null
                    ? part.getContentDisposition().getFileName()
                    : "upload";
            final String contentType = part.getMediaType() != null
                    ? part.getMediaType().toString()
                    : MediaType.APPLICATION_OCTET_STREAM;
            uploads.add(new GalleryMediaUpload(filename, contentType, bytes));
        }
        return uploads;
    }

    private OptionalInsurance readOptionalInsurance(final FormDataBodyPart insurancePart) throws IOException {
        if (insurancePart == null) {
            return OptionalInsurance.empty();
        }
        final InputStream insuranceStream = insurancePart.getEntityAs(InputStream.class);
        if (insuranceStream == null) {
            return OptionalInsurance.empty();
        }
        final byte[] insuranceBytes = binaryPayloadSupport.readValidatedBody(
                insuranceStream, uploadLimitResolver.carInsurance());
        final String insuranceName = insurancePart.getContentDisposition() != null
                ? insurancePart.getContentDisposition().getFileName()
                : "insurance";
        final String insuranceType = insurancePart.getMediaType() != null
                ? insurancePart.getMediaType().toString()
                : MediaType.APPLICATION_OCTET_STREAM;
        return new OptionalInsurance(insuranceName, insuranceType, insuranceBytes);
    }

    private record OptionalInsurance(String fileName, String contentType, byte[] bytes) {
        private static OptionalInsurance empty() {
            return new OptionalInsurance(null, null, null);
        }
    }
}
