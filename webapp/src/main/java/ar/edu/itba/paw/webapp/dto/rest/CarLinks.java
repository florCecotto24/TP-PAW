package ar.edu.itba.paw.webapp.dto.rest;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarModel;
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
     * Links of a car entity. {@code links.model} and {@code links.brand} are there whenever the car has a model,
     * also a pending one: who may read it is decided by the catalog resources. {@code links.cover} is the canonical
     * URN of its cover picture ({@code /cars/{id}/pictures/{pictureId}}); it is omitted when the car has no picture.
     */
    public static CarLinksDto forCar(final Car car, final Long coverPictureId, final UriInfo uriInfo) {
        final CarBuilder builder = car(car.getId(), car.getOwnerId(), uriInfo)
                .modelId(car.getCarModel().map(CarModel::getId).orElse(null))
                .brandId(car.getCarModel().map(CarModel::getBrandId).orElse(null));
        if (coverPictureId != null && coverPictureId > 0) {
            builder.coverPictureId(coverPictureId);
        }
        return builder.build();
    }

    /** The same links as {@link #forCar}, from the card projection. */
    public static CarLinksDto forCarCard(final CarCard card, final UriInfo uriInfo) {
        final Long ownerId = card.getOwnerId();
        final CarBuilder builder = car(
                card.getCarId(),
                ownerId != null && ownerId > 0 ? ownerId : null,
                uriInfo)
                .modelId(card.getModelId())
                .brandId(card.getBrandId());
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

        public CarLinksDto build() {
            CarLinksDto links = CarLinksDto.ofSelf(RestUriUtils.carUri(uriInfo, carId).toString());
            if (ownerId != null && ownerId > 0) {
                links = links
                        .withOwner(RestUriUtils.userUri(uriInfo, ownerId).toString())
                        .withReservations(RestUriUtils.carReservationsUri(uriInfo, ownerId, carId).toString());
            }
            final boolean hasModel = brandId != null && modelId != null;
            links = links
                    .withModel(hasModel
                                    ? RestUriUtils.modelUri(uriInfo, brandId, modelId).toString()
                                    : null)
                    .withBrand(brandId != null ? RestUriUtils.brandUri(uriInfo, brandId).toString() : null)
                    .withPriceInsight(hasModel
                                    ? RestUriUtils.carPriceInsightUri(uriInfo, brandId, modelId, carId).toString()
                                    : null)
                    .withPictures(RestUriUtils.carPicturesUri(uriInfo, carId).toString())
                    .withAvailabilities(RestUriUtils.carAvailabilitiesUri(uriInfo, carId).toString())
                    .withBookableSegments(RestUriUtils.carBookableSegmentsUri(uriInfo, carId).toString())
                    .withInsurance(RestUriUtils.carInsuranceUri(uriInfo, carId).toString())
                    .withEarnings(RestUriUtils.carEarningsUri(uriInfo, carId).toString())
                    .withReviews(RestUriUtils.carReviewsUri(uriInfo, carId).toString())
                    .withSimilar(RestUriUtils.carSimilarUri(uriInfo, carId).toString());
            if (coverPictureId != null && coverPictureId > 0) {
                links = links.withCover(RestUriUtils.carPictureUri(uriInfo, carId, coverPictureId).toString());
            }
            return links;
        }
    }
}
