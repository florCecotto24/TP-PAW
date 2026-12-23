package ar.edu.itba.paw.webapp.support;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.List;
import java.util.stream.Collectors;

import javax.ws.rs.NotFoundException;
import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.glassfish.jersey.media.multipart.FormDataBodyPart;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.dto.GalleryMediaUpload;
import ar.edu.itba.paw.exception.car.CarPictureNotFoundException;
import ar.edu.itba.paw.models.domain.car.CarPicture;
import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarPictureSummary;
import ar.edu.itba.paw.services.car.CarGalleryMediaService;
import ar.edu.itba.paw.services.car.CarPictureService;
import ar.edu.itba.paw.services.file.ImageService;
import ar.edu.itba.paw.services.file.StoredFileService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.dto.rest.PictureDto;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * HTTP binding for car gallery metadata, multipart upload, and binary bytes.
 */
@Component
public final class CarPictureHttpSupport {

    private final CarPictureService carPictureService;
    private final ImageService imageService;
    private final StoredFileService storedFileService;
    private final CarGalleryMediaService carGalleryMediaService;
    private final BinaryPayloadSupport binaryPayloadSupport;
    private final UploadLimitResolver uploadLimitResolver;
    private final CarResourceAccess carResourceAccess;

    @Autowired
    public CarPictureHttpSupport(
            final CarPictureService carPictureService,
            final ImageService imageService,
            final StoredFileService storedFileService,
            final CarGalleryMediaService carGalleryMediaService,
            final BinaryPayloadSupport binaryPayloadSupport,
            final UploadLimitResolver uploadLimitResolver,
            final CarResourceAccess carResourceAccess) {
        this.carResourceAccess = carResourceAccess;
        this.carPictureService = carPictureService;
        this.imageService = imageService;
        this.storedFileService = storedFileService;
        this.carGalleryMediaService = carGalleryMediaService;
        this.binaryPayloadSupport = binaryPayloadSupport;
        this.uploadLimitResolver = uploadLimitResolver;
    }

    public Response list(
            final long carId,
            final PaginationParams paging,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        // Access check inside the support (same pattern as CarAvailabilityHttpSupport) so the
        // controller stays a single delegation.
        carResourceAccess.requireViewableCar(carId, viewer);
        final Page<CarPictureSummary> picturePage = carPictureService.findSummariesByCarPaginated(
                carId, paging.getZeroBasedPage(), paging.getPageSize());
        final List<PictureDto> dtos = picturePage.getContent().stream()
                .map(summary -> PictureDto.from(summary, uriInfo))
                .collect(Collectors.toList());
        final int totalItems = (int) picturePage.getTotalItems();
        if (dtos.isEmpty()) {
            return PaginationLinks.emptyPage(uriInfo, paging.getPage(), paging.getPageSize(), totalItems);
        }
        final Response.ResponseBuilder builder =
                Response.ok(new GenericEntity<List<PictureDto>>(dtos) {})
                        .header(PaginationLinks.TOTAL_COUNT_HEADER, totalItems);
        PaginationLinks.add(builder, uriInfo, paging.getPage(), paging.getPageSize(), totalItems);
        return builder.build();
    }

    public Response add(
            final long carId,
            final FormDataBodyPart filePart,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) throws IOException {
        final InputStream stream = filePart == null ? null : filePart.getEntityAs(InputStream.class);
        final byte[] bytes = binaryPayloadSupport.readValidatedBody(stream, uploadLimitResolver.galleryMedia(filePart));
        final String filename = filePart.getContentDisposition() != null
                ? filePart.getContentDisposition().getFileName()
                : "upload";
        final String contentType = filePart.getMediaType() != null
                ? filePart.getMediaType().toString()
                : MediaType.APPLICATION_OCTET_STREAM;
        final CarPicture created = carGalleryMediaService.appendGalleryMedia(
                viewer.getUserId(),
                carId,
                new GalleryMediaUpload(filename, contentType, bytes));
        final URI location = uriInfo.getBaseUriBuilder()
                .path("cars").path(String.valueOf(carId))
                .path("pictures").path(String.valueOf(created.getId()))
                .build();
        return Response.created(location)
                .entity(PictureDto.from(created, uriInfo))
                .build();
    }

    /** Metadata of one picture, the same representation as its item in {@link #list}. */
    public Response picture(
            final long carId,
            final long pictureId,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        carResourceAccess.requireViewableCar(carId, viewer);
        final CarPictureSummary summary = carPictureService.findSummaryByCarAndId(carId, pictureId)
                .orElseThrow(CarPictureNotFoundException::new);
        return Response.ok(PictureDto.from(summary, uriInfo)).build();
    }

    /** Picture bytes; {@code size} picks a reduced copy of an image (videos are always served whole). */
    public Response pictureBytes(
            final long carId,
            final long pictureId,
            final ImageSize size,
            final RydenUserDetails viewer,
            final Request request) {
        carResourceAccess.requireViewableCar(carId, viewer);
        final CarPicture picture = carPictureService.getCarPictureById(pictureId)
                .filter(p -> p.getCarId() == carId)
                .orElseThrow(CarPictureNotFoundException::new);
        return Response.fromResponse(pictureBytesResponse(picture, size, request))
                .header(HttpHeaders.VARY, HttpHeaders.ACCEPT)
                .build();
    }

    public Response delete(final long carId, final long pictureId) {
        carPictureService.deleteCarPictureForCar(carId, pictureId);
        return Response.noContent().build();
    }

    private Response pictureBytesResponse(final CarPicture picture, final ImageSize size, final Request request) {
        if (picture.isVideo()) {
            final Long storedFileId = picture.getStoredFileId();
            if (storedFileId == null) {
                throw new NotFoundException();
            }
            return storedFileService.findContentById(storedFileId)
                    .map(content -> CacheableBinaryResponses.versioned(request, content))
                    .orElseThrow(NotFoundException::new);
        }
        final Long imageId = picture.getImageId();
        if (imageId == null) {
            throw new NotFoundException();
        }
        return imageService.getImageContent(imageId, size)
                .map(content -> CacheableBinaryResponses.versioned(request, content))
                .orElseThrow(NotFoundException::new);
    }
}
