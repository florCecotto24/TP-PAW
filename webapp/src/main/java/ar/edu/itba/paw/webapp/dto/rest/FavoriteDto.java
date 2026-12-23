package ar.edu.itba.paw.webapp.dto.rest;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.car.FavCar;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/**
 * A user's favorite mark on a car ({@code favorite.v1+json}), canonical URN
 * {@code /users/{id}/favorites/{carId}}. The car URN is exposed under {@code links.car}.
 */
public final class FavoriteDto {

    private String createdAt;
    private FavoriteLinksDto links;

    private FavoriteDto() {
    }

    public static FavoriteDto from(final FavCar favorite, final UriInfo uriInfo) {
        final long userId = favorite.getId().getUserId();
        final long carId = favorite.getId().getCarId();
        final String carUri = RestUriUtils.carUri(uriInfo, carId).toString();
        final FavoriteDto dto = new FavoriteDto();
        dto.createdAt = RestDateTimes.format(favorite.getFavoritedAt());
        dto.links = FavoriteLinksDto.ofSelf(RestUriUtils.userFavoriteUri(uriInfo, userId, carId).toString())
                .withCar(carUri)
                .withUser(RestUriUtils.userUri(uriInfo, userId).toString());
        return dto;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public FavoriteLinksDto getLinks() {
        return links;
    }
}
