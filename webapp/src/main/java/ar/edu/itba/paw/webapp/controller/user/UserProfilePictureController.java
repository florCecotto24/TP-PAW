package ar.edu.itba.paw.webapp.controller.user;

import java.io.IOException;
import java.io.InputStream;

import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.GET;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.method.P;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.webapp.api.common.BinaryMediaTypes;
import ar.edu.itba.paw.webapp.support.UserProfilePictureHttpSupport;

/**
 * Profile picture sub-resource ({@code /users/{id}/profile-picture}). HTTP routing only.
 *
 * Mutations are gated declaratively ({@code @PreAuthorize}, backed by the
 * {@code userResourceAccess}/{@code currentUserResolver} beans referenced by name); GET is public.
 * PUT accepts the raw image as the body (JPEG, PNG, GIF or WebP; see {@code openapi.yaml}), not multipart.
 */
@Path("/users/{id}/profile-picture")
@Component
public class UserProfilePictureController {

    private final UserProfilePictureHttpSupport userProfilePictureHttpSupport;

    @Context
    private Request request;

    @Context
    private HttpHeaders httpHeaders;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public UserProfilePictureController(final UserProfilePictureHttpSupport userProfilePictureHttpSupport) {
        this.userProfilePictureHttpSupport = userProfilePictureHttpSupport;
    }

    /**
     * {@code size} ({@code thumb} or {@code medium}) asks for a reduced copy; without it, the original.
     * {@code v} is the version the user links put in this URL.
     */
    @GET
    @Produces({BinaryMediaTypes.IMAGE_JPEG, BinaryMediaTypes.IMAGE_PNG, BinaryMediaTypes.IMAGE_GIF,
            BinaryMediaTypes.IMAGE_WEBP})
    public Response getProfilePicture(
            @PathParam("id") final long id,
            @QueryParam("size") final ImageSize size,
            @QueryParam("v") final String version) {
        return userProfilePictureHttpSupport.download(id, size, version, request);
    }

    @PUT
    @Consumes({BinaryMediaTypes.IMAGE_JPEG, BinaryMediaTypes.IMAGE_PNG, BinaryMediaTypes.IMAGE_GIF,
            BinaryMediaTypes.IMAGE_WEBP})
    @PreAuthorize("@userResourceAccess.isSelf(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response uploadProfilePicture(
            @P("id") @PathParam("id") final long id,
            final InputStream body) throws IOException {
        return userProfilePictureHttpSupport.upload(id, body, httpHeaders, uriInfo);
    }

    @DELETE
    @PreAuthorize("@userResourceAccess.isSelf(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response deleteProfilePicture(@P("id") @PathParam("id") final long id) {
        return userProfilePictureHttpSupport.delete(id);
    }
}
