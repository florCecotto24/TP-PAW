package ar.edu.itba.paw.webapp.controller.user;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.validation.Valid;
import javax.validation.constraints.NotNull;
import javax.ws.rs.Consumes;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.DELETE;
import javax.ws.rs.GET;
import javax.ws.rs.PATCH;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.security.access.method.P;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.form.user.AccountCodeRequestForm;
import ar.edu.itba.paw.webapp.form.user.UserCreateForm;
import ar.edu.itba.paw.webapp.form.user.UserPatchForm;
import ar.edu.itba.paw.webapp.support.CurrentUserResolver;
import ar.edu.itba.paw.webapp.support.PaginationSupport;
import ar.edu.itba.paw.webapp.support.UserCollectionSupport;
import ar.edu.itba.paw.webapp.support.UserPatchSupport;
import ar.edu.itba.paw.webapp.support.UserRepresentationSupport;
import ar.edu.itba.paw.webapp.validation.constraint.user.ValidUserRole;

/**
 * Users resource ({@code /users}, {@code /users/{id}}).
 * HTTP routing only; collection / PATCH binding lives in {@code *Support} helpers.
 *
 * Public, private and contact representations are selected via {@code Accept} (fixed schemas),
 * not by trimming fields for the same MIME type.
 *
 * {@code PATCH /users/{id}} uses a single JSON partial body ({@link UserPatchForm}) rather than
 * vendor MIME types per operation. One resource URI, field presence routes to
 * profile / password / admin updates.
 *
 * {@code POST /users} creates an account, or, by {@code Content-Type}, asks for a password-reset code or a
 * new verification code for an address. Those two answer 204 whether or not the address has an account.
 */
@Path("/users")
@Component
public class UserController {

    private final CurrentUserResolver currentUserResolver;
    private final UserRepresentationSupport userRepresentationSupport;
    private final UserCollectionSupport userCollectionSupport;
    private final UserPatchSupport userPatchSupport;
    private final PaginationSupport paginationSupport;

    @Context
    private UriInfo uriInfo;

    @Context
    private HttpServletRequest servletRequest;

    @Context
    private HttpServletResponse servletResponse;

    @Autowired
    public UserController(
            final CurrentUserResolver currentUserResolver,
            final UserRepresentationSupport userRepresentationSupport,
            final UserCollectionSupport userCollectionSupport,
            final UserPatchSupport userPatchSupport,
            final PaginationSupport paginationSupport) {
        this.currentUserResolver = currentUserResolver;
        this.userRepresentationSupport = userRepresentationSupport;
        this.userCollectionSupport = userCollectionSupport;
        this.userPatchSupport = userPatchSupport;
        this.paginationSupport = paginationSupport;
    }

    /** The admin roster, filtered by {@code ?email=}, {@code blocked}, {@code role} or {@code q}. */
    @GET
    @Produces(VndMediaType.USER_PRIVATE_LIST_V1_JSON)
    @PreAuthorize("@userResourceAccess.isAdmin()")
    public Response listUsers(
            @QueryParam("page") @DefaultValue("1") final int page,
            @QueryParam("pageSize") final Integer pageSizeParam,
            @QueryParam("blocked") final Boolean blocked,
            @QueryParam("role") @ValidUserRole final String role,
            @QueryParam("q") final String query,
            @QueryParam("email") final String email) {
        return userCollectionSupport.list(
                paginationSupport.forDefaultCollection(page, pageSizeParam),
                blocked,
                role,
                query,
                email,
                uriInfo);
    }

    /**
     * Creates an account: a registration, or an admin when the body says {@code "role": "admin"},
     * which only an admin may ask for.
     */
    @POST
    @Consumes(VndMediaType.USER_CREATE_V1_JSON)
    @Produces(VndMediaType.USER_V1_JSON)
    @PreAuthorize("@userResourceAccess.canCreateUser(#form)")
    public Response createUser(@P("form") @NotNull @Valid final UserCreateForm form) {
        return userCollectionSupport.create(
                form,
                currentUserResolver.currentPrincipalOrNull(),
                LocaleContextHolder.getLocale(),
                uriInfo);
    }

    /** Asks for a password-reset code for an address; 204 whether or not it has an account. */
    @POST
    @Consumes(VndMediaType.USER_PASSWORD_RESET_V1_JSON)
    public Response requestPasswordReset(@NotNull @Valid final AccountCodeRequestForm form) {
        return userCollectionSupport.requestPasswordReset(form, LocaleContextHolder.getLocale());
    }

    /** Asks for a new email-verification code for an address; 204 whether or not it has an account. */
    @POST
    @Consumes(VndMediaType.USER_VERIFICATION_CODE_V1_JSON)
    public Response requestVerificationCode(@NotNull @Valid final AccountCodeRequestForm form) {
        return userCollectionSupport.requestVerificationCode(form, LocaleContextHolder.getLocale());
    }

    @GET
    @Path("/{id}")
    @Produces(VndMediaType.USER_V1_JSON)
    public Response getUser(@PathParam("id") final long id) {
        return userRepresentationSupport.getPublicResponse(id, uriInfo);
    }

    // The lower qs of the next two keeps a wildcard or missing Accept on getUser: without it the three tie.
    @GET
    @Path("/{id}")
    @Produces(VndMediaType.USER_CONTACT_V1_JSON + ";qs=0.5")
    @PreAuthorize("@userResourceAccess.canViewContact(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response getUserContact(@P("id") @PathParam("id") final long id) {
        return userRepresentationSupport.getContactResponse(id, uriInfo);
    }

    @GET
    @Path("/{id}")
    @Produces(VndMediaType.USER_PRIVATE_V1_JSON + ";qs=0.4")
    @PreAuthorize("@userResourceAccess.canViewPrivate(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response getUserPrivate(@P("id") @PathParam("id") final long id) {
        return userRepresentationSupport.getPrivateResponse(id, uriInfo);
    }

    @DELETE
    @Path("/{id}")
    @PreAuthorize("@userResourceAccess.isSelfOrAdmin(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response deleteUser(@P("id") @PathParam("id") final long id) {
        return userCollectionSupport.delete(id, currentUserResolver.currentPrincipalOrNull());
    }

    // Self covers the holder of a mailed reset or verification code too (Basic email:code, only for its own account).
    // Per-field permissions are checked by UserResourceAccess from UserPatchSupport. Every caller let in may read the
    // private view, so it is the type of the body and of the answer.
    @PATCH
    @Path("/{id}")
    @Consumes(VndMediaType.USER_PRIVATE_V1_JSON)
    @Produces(VndMediaType.USER_PRIVATE_V1_JSON)
    @PreAuthorize("@userResourceAccess.isSelfOrAdmin(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response patchUser(
            @P("id") @PathParam("id") final long id, @NotNull @Valid final UserPatchForm patch) {
        return userPatchSupport.apply(
                id,
                patch,
                currentUserResolver.currentPrincipalOrNull(),
                uriInfo,
                servletRequest,
                servletResponse);
    }
}
