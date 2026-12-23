package ar.edu.itba.paw.services.car;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.dto.GalleryMediaUpload;
import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.models.domain.car.CarPicture;
import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.util.media.CarGalleryMediaContentTypes;
import ar.edu.itba.paw.policy.CarGalleryUploadPolicy;
import ar.edu.itba.paw.services.file.ImageService;
import ar.edu.itba.paw.services.file.StoredFileService;

@Service
public class CarGalleryMediaServiceImpl implements CarGalleryMediaService {

    private final ImageService imageService;
    private final StoredFileService storedFileService;
    private final CarPictureService carPictureService;
    private final CarService carService;
    private final CarGalleryUploadPolicy carGalleryUploadPolicy;

    /** {@code @Lazy} on {@link CarService} breaks the cycle with {@link CarServiceImpl}, which injects this service. */
    @Autowired
    public CarGalleryMediaServiceImpl(
            final ImageService imageService,
            final StoredFileService storedFileService,
            final CarPictureService carPictureService,
            @Lazy final CarService carService,
            final CarGalleryUploadPolicy carGalleryUploadPolicy) {
        this.imageService = imageService;
        this.storedFileService = storedFileService;
        this.carPictureService = carPictureService;
        this.carService = carService;
        this.carGalleryUploadPolicy = carGalleryUploadPolicy;
    }

    /**
     * Deliberately NOT {@code @Transactional}: pure in-memory count over upload DTOs (no persistence).
     */
    @Override
    public int countNonEmptyGalleryUploads(final List<GalleryMediaUpload> galleryMedia) {
        if (galleryMedia == null || galleryMedia.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (final GalleryMediaUpload media : galleryMedia) {
            if (media.getData() != null && media.getData().length > 0) {
                count++;
            }
        }
        return count;
    }

    /**
     * Deliberately NOT {@code @Transactional}: pure in-memory content-type scan (no persistence).
     */
    @Override
    public boolean hasNonEmptyImageUpload(final List<GalleryMediaUpload> galleryMedia) {
        if (galleryMedia == null || galleryMedia.isEmpty()) {
            return false;
        }
        for (final GalleryMediaUpload media : galleryMedia) {
            if (media.getData() == null || media.getData().length == 0) {
                continue;
            }
            if (CarGalleryMediaContentTypes.isImageContentType(media.getContentType())) {
                return true;
            }
        }
        return false;
    }

    @Override
    @Transactional
    public CarPicture appendGalleryMedia(final long ownerId, final long carId, final GalleryMediaUpload media) {
        carService.getCarById(carId)
                .filter(car -> car.isOwnedBy(ownerId))
                .orElseThrow(() -> new CarNotFoundException(carId));
        // Same transaction as the insert, under the car lock: a concurrent upload waits and reads our order.
        carService.lockForGalleryWrite(ownerId, carId);
        final int maxItems = carGalleryUploadPolicy.getMaxItems();
        if (carPictureService.countByCarId(carId) >= maxItems) {
            throw new CarValidationException(MessageKeys.CAR_GALLERY_TOO_MANY_ITEMS, maxItems);
        }
        final int displayOrder = carPictureService.findMaxDisplayOrderByCarId(carId) + 1;
        final CarPicture added = attachSingleGalleryMedia(ownerId, carId, media, displayOrder);
        carService.activateIfComplete(carId);
        return added;
    }

    private CarPicture attachSingleGalleryMedia(
            final long ownerId,
            final long carId,
            final GalleryMediaUpload media,
            final int displayOrder) {
        if (media.getData() == null || media.getData().length == 0) {
            throw new CarValidationException(MessageKeys.CAR_GALLERY_MEDIA_INVALID_TYPE);
        }
        if (CarGalleryMediaContentTypes.isImageContentType(media.getContentType())) {
            final Image image = imageService.createImage(
                    media.getFilename(), media.getContentType(), media.getData());
            return carPictureService.createCarPicture(carId, image.getId(), displayOrder);
        }
        final String videoContentType =
                CarGalleryMediaContentTypes.detectVideoContentType(media.getContentType(), media.getData())
                        .orElseThrow(() -> new CarValidationException(MessageKeys.CAR_GALLERY_MEDIA_INVALID_TYPE));
        final StoredFile video = storedFileService.create(
                ownerId,
                media.getFilename() != null ? media.getFilename() : "video",
                videoContentType,
                media.getData());
        return carPictureService.createCarPictureFromVideo(carId, video.getId(), displayOrder);
    }

    @Override
    @Transactional
    public void attachGalleryMedia(
            final long ownerId,
            final long carId,
            final List<GalleryMediaUpload> galleryMedia,
            final int startingDisplayOrder) {
        if (galleryMedia == null || galleryMedia.isEmpty()) {
            return;
        }
        final int maxItems = carGalleryUploadPolicy.getMaxItems();
        if (countNonEmptyGalleryUploads(galleryMedia) > maxItems) {
            throw new CarValidationException(MessageKeys.CAR_GALLERY_TOO_MANY_ITEMS, maxItems);
        }
        int displayOrder = startingDisplayOrder;
        for (final GalleryMediaUpload media : galleryMedia) {
            if (media.getData() == null || media.getData().length == 0) {
                continue;
            }
            attachSingleGalleryMedia(ownerId, carId, media, displayOrder++);
        }
    }
}
