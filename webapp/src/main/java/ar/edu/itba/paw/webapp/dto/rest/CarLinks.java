package ar.edu.itba.paw.webapp.dto.rest;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/** Hypermedia links block for {@link CarDto}. */
public final class CarLinks {

    private CarLinks() {
    }

    public static CarBuilder car(final long carId, final Long ownerId, final UriInfo uriInfo) {
        return new CarBuilder(carId, ownerId, uriInfo);
    }

    /**
     * Links of a car entity. {@code links.cover} is the canonical URN of its cover picture
     * ({@code /cars/{id}/pictures/{pictureId}}); it is omitted when the car has no picture.
     */
    public static LinksDto forCar(final Car car, final Long coverPictureId, final UriInfo uriInfo) {
        // A pending model (and its brand) is admin-only, so its links would answer 404: they are left out.
        final Long modelId = car.getCarModel().filter(m -> m.isValidated()).map(m -> m.getId()).orElse(null);
        final Long brandId = car.getCarModel().filter(m -> m.isValidated()).map(m -> m.getBrandId()).orElse(null);
        final CarBuilder builder = car(car.getId(), car.getOwnerId(), uriInfo)
                .modelId(modelId)
                .brandId(brandId);
        if (coverPictureId != null && coverPictureId > 0) {
            builder.coverPictureId(coverPictureId);
        }
        return builder.build();
    }

    /** Browse/favorites card projection: {@code links.cover} → the cover picture's canonical URN. */
    public static LinksDto forCarCard(final CarCard card, final UriInfo uriInfo) {
        final Long ownerId = card.getOwnerId();
        final CarBuilder builder = car(
                card.getCarId(),
                ownerId != null && ownerId > 0 ? ownerId : null,
                uriInfo);
        if (card.getCoverPictureId() > 0) {
            builder.coverPictureId(card.getCoverPictureId());
        }
        return builder.build();
    }

    public static final class CarBuilder {

        private final long carId;
        private final Long ownerId;
        private final UriInfo uriInfo;
        private Long modelId;
        private Long brandId;
        private Long coverPictureId;

        private CarBuilder(final long carId, final Long ownerId, final UriInfo uriInfo) {
            this.carId = carId;
            this.ownerId = ownerId;
            this.uriInfo = uriInfo;
        }

        public CarBuilder modelId(final Long modelId) {
            this.modelId = modelId;
            return this;
        }

        public CarBuilder brandId(final Long brandId) {
            this.brandId = brandId;
            return this;
        }

        /** Exposes {@code links.cover} → {@code GET /cars/{id}/pictures/{pictureId}} (the cover's own URN). */
        public CarBuilder coverPictureId(final long coverPictureId) {
            this.coverPictureId = coverPictureId;
            return this;
        }

        public LinksDto build() {
            LinksDto links = LinksDto.ofSelf(RestUriUtils.carUri(uriInfo, carId).toString());
            if (ownerId != null && ownerId > 0) {
                links = links.withRelated("owner", RestUriUtils.userUri(uriInfo, ownerId).toString());
            }
            links = links
                    .withRelated(
                            "model",
                            modelId != null
                                    ? RestUriUtils.modelUri(uriInfo, modelId).toString()
                                    : null)
                    .withRelated("brand", brandId != null ? RestUriUtils.brandUri(uriInfo, brandId).toString() : null)
                    .withRelated(
                            "price-insight",
                            modelId != null
                                    ? RestUriUtils.carPriceInsightUri(uriInfo, modelId, carId).toString()
                                    : null)
                    .withRelated("pictures", RestUriUtils.carPicturesUri(uriInfo, carId).toString())
                    .withRelated("availabilities", RestUriUtils.carAvailabilitiesUri(uriInfo, carId).toString())
                    .withRelated("bookable-segments", RestUriUtils.carBookableSegmentsUri(uriInfo, carId).toString())
                    .withRelated("insurance", RestUriUtils.carInsuranceUri(uriInfo, carId).toString())
                    .withRelated("reviews", RestUriUtils.carReviewsUri(uriInfo, carId).toString())
                    .withRelated("similar", RestUriUtils.carSimilarUri(uriInfo, carId).toString());
            if (coverPictureId != null && coverPictureId > 0) {
                links = links.withRelated(
                        "cover",
                        RestUriUtils.carPictureUri(uriInfo, carId, coverPictureId).toString());
            }
            return links;
        }
    }
}
