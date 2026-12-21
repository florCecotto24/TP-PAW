package ar.edu.itba.paw.webapp.dto.rest;

import java.time.format.DateTimeFormatter;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.car.FavCar;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/**
 * A user's favorite mark on a car ({@code favorite.v1+json}), canonical URN
 * {@code /users/{id}/favorites/{carId}}. The car URN is exposed under {@code links.car}.
 */
public final class FavoriteDto {

    private static final DateTimeFormatter ISO_OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private String createdAt;
    private FavoriteLinksDto links;

    public FavoriteDto() {
    }

    public static FavoriteDto from(final FavCar favorite, final UriInfo uriInfo) {
        final long userId = favorite.getId().getUserId();
        final long carId = favorite.getId().getCarId();
        final String carUri = RestUriUtils.carUri(uriInfo, carId).toString();
        final FavoriteDto dto = new FavoriteDto();
        dto.createdAt = favorite.getFavoritedAt() == null ? null : ISO_OFFSET.format(favorite.getFavoritedAt());
        dto.links = FavoriteLinksDto.ofSelf(RestUriUtils.userFavoriteUri(uriInfo, userId, carId).toString())
                .withCar(carUri)
                .withUser(RestUriUtils.userUri(uriInfo, userId).toString());
        return dto;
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
