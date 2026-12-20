package ar.edu.itba.paw.webapp.dto.rest;

import java.time.format.DateTimeFormatter;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.car.FavCar;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/**
 * A user's favorite mark on a car ({@code favorite.v1+json}), canonical URN
 * {@code /users/{id}/favorites/{carId}}. The same representation is read and written: a
 * {@code POST} to the collection sends {@code car} (the car URN); {@code createdAt} and
 * {@code links} are server-generated.
 */
public final class FavoriteDto {

    private static final DateTimeFormatter ISO_OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private String car;
    private String createdAt;
    private FavoriteLinksDto links;

    public FavoriteDto() {
    }

    public static FavoriteDto from(final FavCar favorite, final UriInfo uriInfo) {
        final long userId = favorite.getId().getUserId();
        final long carId = favorite.getId().getCarId();
        final String carUri = RestUriUtils.carUri(uriInfo, carId).toString();
        final FavoriteDto dto = new FavoriteDto();
        dto.car = carUri;
        dto.createdAt = favorite.getFavoritedAt() == null ? null : ISO_OFFSET.format(favorite.getFavoritedAt());
        dto.links = FavoriteLinksDto.ofSelf(RestUriUtils.userFavoriteUri(uriInfo, userId, carId).toString())
                .withCar(carUri)
                .withUser(RestUriUtils.userUri(uriInfo, userId).toString());
        return dto;
    }

    public String getCar() {
        return car;
    }

    public void setCar(final String car) {
        this.car = car;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(final String createdAt) {
        this.createdAt = createdAt;
    }

    public FavoriteLinksDto getLinks() {
        return links;
    }

    public void setLinks(final FavoriteLinksDto links) {
        this.links = links;
    }
}
