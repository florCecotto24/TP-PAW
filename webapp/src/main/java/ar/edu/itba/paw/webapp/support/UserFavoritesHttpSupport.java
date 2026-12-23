package ar.edu.itba.paw.webapp.support;

import java.util.List;
import java.util.stream.Collectors;

import javax.ws.rs.NotFoundException;
import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.domain.car.FavCar;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.services.car.FavCarService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.FavoriteCreateDto;
import ar.edu.itba.paw.webapp.dto.rest.FavoriteDto;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/**
 * HTTP binding for {@code /users/{id}/favorites}: each favorite is a resource
 * ({@code /users/{id}/favorites/{carId}}) created by {@code POST} with the car URN in the body.
 * The favorite cars themselves, with content, are the {@code GET /cars?favoriteOf=} filter.
 */
@Component
public final class UserFavoritesHttpSupport {

    private final UserService userService;
    private final FavCarService favCarService;

    @Autowired
    public UserFavoritesHttpSupport(final UserService userService, final FavCarService favCarService) {
        this.userService = userService;
        this.favCarService = favCarService;
    }

    /**
     * Favorites of {@code userId}, newest first. With {@code carUri} it returns that car's favorite
     * (0 or 1 items), so a client can learn whether a car is favorited and which URN to delete.
     */
    public Response list(
            final long userId, final String carUri, final PaginationParams paging, final UriInfo uriInfo) {
        requireUser(userId);
        if (carUri != null) {
            final long carId = RestUriPaths.parseCarId(carUri);
            final List<FavoriteDto> match = favCarService.findFavorite(carId, userId)
                    .map(favorite -> List.of(FavoriteDto.from(favorite, uriInfo)))
                    .orElse(List.of());
            if (match.isEmpty()) {
                return Response.noContent().build();
            }
            final Response.ResponseBuilder lookup = Response.ok(new GenericEntity<List<FavoriteDto>>(match) {})
                    .type(VndMediaType.FAVORITE_LIST_V1_JSON)
                    .header(PaginationLinks.TOTAL_COUNT_HEADER, match.size());
            PaginationLinks.add(lookup, uriInfo, 1, paging.getPageSize(), match.size());
            return lookup.build();
        }
        final Page<FavCar> favorites =
                favCarService.findFavorites(userId, paging.getZeroBasedPage(), paging.getPageSize());
        if (favorites.getContent().isEmpty()) {
            return PaginationLinks.emptyPage(
                    uriInfo, paging.getPage(), paging.getPageSize(), favorites.getTotalItems());
        }
        final List<FavoriteDto> dtos = favorites.getContent().stream()
                .map(favorite -> FavoriteDto.from(favorite, uriInfo))
                .collect(Collectors.toList());
        final Response.ResponseBuilder builder = Response.ok(new GenericEntity<List<FavoriteDto>>(dtos) {})
                .type(VndMediaType.FAVORITE_LIST_V1_JSON)
                .header(PaginationLinks.TOTAL_COUNT_HEADER, favorites.getTotalItems());
        PaginationLinks.add(
                builder, uriInfo, paging.getPage(), paging.getPageSize(), (int) favorites.getTotalItems());
        return builder.build();
    }

    /** {@code POST}: creates the favorite of the car named by URN in the body; {@code 201} + {@code Location}. */
    public Response create(final long userId, final FavoriteCreateDto body, final UriInfo uriInfo) {
        requireUser(userId);
        final long carId = RestUriPaths.parseCarId(body.getCar());
        final FavCar created = favCarService.addFavorite(carId, userId);
        return Response.created(RestUriUtils.userFavoriteUri(uriInfo, userId, carId))
                .entity(FavoriteDto.from(created, uriInfo))
                .type(VndMediaType.FAVORITE_V1_JSON)
                .build();
    }

    public Response get(final long userId, final long carId, final UriInfo uriInfo) {
        requireUser(userId);
        final FavCar favorite = favCarService.findFavorite(carId, userId).orElseThrow(NotFoundException::new);
        return Response.ok(FavoriteDto.from(favorite, uriInfo))
                .type(VndMediaType.FAVORITE_V1_JSON)
                .build();
    }

    public Response remove(final long userId, final long carId) {
        requireUser(userId);
        favCarService.removeFavorite(carId, userId);
        return Response.noContent().build();
    }

    private void requireUser(final long userId) {
        userService.getUserById(userId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
    }
}
