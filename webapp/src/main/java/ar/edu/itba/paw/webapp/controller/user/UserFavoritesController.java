package ar.edu.itba.paw.webapp.controller.user;

import javax.validation.Valid;
import javax.validation.constraints.NotNull;
import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.method.P;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.FavoriteCreateDto;
import ar.edu.itba.paw.webapp.support.PaginationSupport;
import ar.edu.itba.paw.webapp.support.UserFavoritesHttpSupport;

/**
 * Favorite cars ({@code /users/{id}/favorites}). HTTP routing only.
 * Authorization is declarative ({@code @PreAuthorize} on self).
 */
@Path("/users/{id}/favorites")
@Component
public class UserFavoritesController {

    private final UserFavoritesHttpSupport userFavoritesHttpSupport;
    private final PaginationSupport paginationSupport;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public UserFavoritesController(
            final UserFavoritesHttpSupport userFavoritesHttpSupport,
            final PaginationSupport paginationSupport) {
        this.userFavoritesHttpSupport = userFavoritesHttpSupport;
        this.paginationSupport = paginationSupport;
    }

    /**
     * The user's favorites ({@code favorite.v1+json}), newest first. {@code car=<car URN>} narrows it
     * to that car's favorite (0 or 1 items). An admin may read them, as the cars of
     * {@code favoriteOf}, but never change them.
     */
    @GET
    @Produces(VndMediaType.FAVORITE_LIST_V1_JSON)
    @PreAuthorize("@userResourceAccess.isSelfOrAdmin(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response listFavorites(
            @P("id") @PathParam("id") final long id,
            @QueryParam("car") final String car,
            @QueryParam("page") @DefaultValue("1") final int page,
            @QueryParam("pageSize") final Integer pageSizeParam) {
        return userFavoritesHttpSupport.list(
                id, car, paginationSupport.forDefaultCollection(page, pageSizeParam), uriInfo);
    }

    @POST
    @Consumes(VndMediaType.FAVORITE_V1_JSON)
    @Produces(VndMediaType.FAVORITE_V1_JSON)
    @PreAuthorize("@userResourceAccess.isSelf(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response addFavorite(
            @P("id") @PathParam("id") final long id, @NotNull @Valid final FavoriteCreateDto favorite) {
        return userFavoritesHttpSupport.create(id, favorite, uriInfo);
    }

    @GET
    @Path("/{carId}")
    @Produces(VndMediaType.FAVORITE_V1_JSON)
    @PreAuthorize("@userResourceAccess.isSelfOrAdmin(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response getFavorite(
            @P("id") @PathParam("id") final long id, @PathParam("carId") final long carId) {
        return userFavoritesHttpSupport.get(id, carId, uriInfo);
    }

    @DELETE
    @Path("/{carId}")
    @PreAuthorize("@userResourceAccess.isSelf(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response removeFavorite(
            @P("id") @PathParam("id") final long id, @PathParam("carId") final long carId) {
        return userFavoritesHttpSupport.remove(id, carId);
    }
}
