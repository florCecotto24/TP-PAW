package ar.edu.itba.paw.webapp.support;

import java.util.List;

import org.springframework.stereotype.Component;

import ar.edu.itba.paw.dto.GalleryMediaUpload;
import ar.edu.itba.paw.models.domain.car.CarPicture;
import ar.edu.itba.paw.services.car.CarGalleryMediaService;

/**
 * Thin HTTP-layer facade over {@link CarGalleryMediaService} for REST car publish / picture POST.
 */
@Component
public class CarGalleryUploadSupport {

    private final CarGalleryMediaService carGalleryMediaService;

    public CarGalleryUploadSupport(final CarGalleryMediaService carGalleryMediaService) {
        this.carGalleryMediaService = carGalleryMediaService;
    }

    public CarPicture appendGalleryMedia(final long ownerId, final long carId, final GalleryMediaUpload media) {
        return carGalleryMediaService.appendGalleryMedia(ownerId, carId, media);
    }

    public void attachGalleryMedia(
            final long ownerId,
            final long carId,
            final List<GalleryMediaUpload> galleryMedia,
            final int startingDisplayOrder) {
        carGalleryMediaService.attachGalleryMedia(ownerId, carId, galleryMedia, startingDisplayOrder);
    }
}
