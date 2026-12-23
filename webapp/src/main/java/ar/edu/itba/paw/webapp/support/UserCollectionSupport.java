package ar.edu.itba.paw.webapp.support;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.services.user.EmailVerificationService;
import ar.edu.itba.paw.services.user.PasswordResetService;
import ar.edu.itba.paw.services.user.UserAccountDeletionService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.UserPrivateDto;
import ar.edu.itba.paw.webapp.form.user.AccountCodeRequestForm;
import ar.edu.itba.paw.webapp.form.user.UserCreateForm;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import ar.edu.itba.paw.webapp.validation.ValidationGroups;

/**
 * Collection and lifecycle HTTP binding for {@code /users} (admin roster, create, the two code requests,
 * delete).
 */
@Component
public final class UserCollectionSupport {

    private final UserService userService;
    private final AdminService adminService;
    private final UserAccountDeletionService userAccountDeletionService;
    private final PasswordResetService passwordResetService;
    private final EmailVerificationService emailVerificationService;
    private final FormValidationSupport formValidationSupport;
    private final UserRepresentationSupport userRepresentationSupport;

    @Autowired
    public UserCollectionSupport(
            final UserService userService,
            final AdminService adminService,
            final UserAccountDeletionService userAccountDeletionService,
            final PasswordResetService passwordResetService,
            final EmailVerificationService emailVerificationService,
            final FormValidationSupport formValidationSupport,
            final UserRepresentationSupport userRepresentationSupport) {
        this.userService = userService;
        this.adminService = adminService;
        this.userAccountDeletionService = userAccountDeletionService;
        this.passwordResetService = passwordResetService;
        this.emailVerificationService = emailVerificationService;
        this.formValidationSupport = formValidationSupport;
        this.userRepresentationSupport = userRepresentationSupport;
    }

    /**
     * {@code GET /users}, the admin roster. With {@code ?email=} the answer is the collection with that one
     * account, a single page, or 204.
     */
    public Response list(
            final PaginationParams paging,
            final Boolean blocked,
            final String role,
            final String query,
            final String email,
            final UriInfo uriInfo) {
        return email != null
                ? privateLookup(email, paging, uriInfo)
                : privateRoster(paging, blocked, role, query, uriInfo);
    }

    /** {@code POST /users} with the password-reset type: always 204, so it never tells whether there is an account. */
    public Response requestPasswordReset(final AccountCodeRequestForm form, final Locale locale) {
        passwordResetService.requestPasswordReset(form.getEmail(), locale);
        return Response.noContent().build();
    }

    /** {@code POST /users} with the verification-code type: always 204, as {@link #requestPasswordReset}. */
    public Response requestVerificationCode(final AccountCodeRequestForm form, final Locale locale) {
        emailVerificationService.requestVerificationCode(form.getEmail(), locale);
        return Response.noContent().build();
    }

    private Response privateLookup(final String email, final PaginationParams paging, final UriInfo uriInfo) {
        final Optional<User> user = findLiveByEmail(email);
        if (user.isEmpty()) {
            return Response.noContent().build();
        }
        final List<UserPrivateDto> dtos = userRepresentationSupport.toPrivateDtos(List.of(user.get()), uriInfo);
        final Response.ResponseBuilder builder = Response.ok(new GenericEntity<List<UserPrivateDto>>(dtos) {})
                .type(VndMediaType.USER_PRIVATE_LIST_V1_JSON)
                .header(PaginationLinks.TOTAL_COUNT_HEADER, dtos.size());
        PaginationLinks.add(builder, uriInfo, 1, paging.getPageSize(), dtos.size());
        return builder.build();
    }

    private Response privateRoster(
            final PaginationParams paging,
            final Boolean blocked,
            final String role,
            final String query,
            final UriInfo uriInfo) {
        final Page<User> usersPage = adminService.listUsers(
                paging.getZeroBasedPage(), paging.getPageSize(), blocked,
                UserRole.fromPersistenceName(role).orElse(null), query);
        if (usersPage.getContent().isEmpty()) {
            // No match, or a page past the last one: a 204 whose links lead back to the pages with accounts.
            return PaginationLinks.emptyPage(
                    uriInfo, paging.getPage(), paging.getPageSize(), usersPage.getTotalItems());
        }
        final List<UserPrivateDto> dtos =
                userRepresentationSupport.toPrivateDtos(usersPage.getContent(), uriInfo);
        final Response.ResponseBuilder builder = Response.ok(new GenericEntity<List<UserPrivateDto>>(dtos) {})
                .type(VndMediaType.USER_PRIVATE_LIST_V1_JSON)
                .header(PaginationLinks.TOTAL_COUNT_HEADER, usersPage.getTotalItems());
        PaginationLinks.add(
                builder, uriInfo, paging.getPage(), paging.getPageSize(), (int) usersPage.getTotalItems());
        return builder.build();
    }

    /** A deleted account keeps a placeholder address ({@code deleted-<id>@invalid}) that is nobody's email. */
    private Optional<User> findLiveByEmail(final String email) {
        return userService.findByEmail(email).filter(user -> !user.isDeleted());
    }

    /**
     * {@code POST /users}. {@code UserController} only lets an admin ask for the {@code admin} role, so
     * there {@code viewer} is never null. The answer is always the public user: nothing after the
     * creation depends on who asks or on {@code Accept}.
     */
    public Response create(
            final UserCreateForm form,
            final RydenUserDetails viewer,
            final Locale locale,
            final UriInfo uriInfo) {
        final User created = form.requestsAdminRole()
                ? createAdmin(form, viewer.getUserId(), locale)
                : register(form, locale);
        return Response.created(userLocation(uriInfo, created.getId()))
                .type(VndMediaType.USER_V1_JSON)
                .entity(userRepresentationSupport.toPublicDto(created, uriInfo))
                .build();
    }

    private User register(final UserCreateForm form, final Locale locale) {
        formValidationSupport.validate(form, ValidationGroups.OnRegistration.class);
        return userService.registerUserRequiringAccountConfirmation(
                form.getEmail(),
                form.getForename(),
                form.getSurname(),
                form.getPassword(),
                form.getPasswordConfirm(),
                locale);
    }

    private User createAdmin(final UserCreateForm form, final long actingAdminId, final Locale locale) {
        formValidationSupport.validate(form, ValidationGroups.OnCreateAdminUser.class);
        return adminService.createAdminUser(
                form.getEmail(),
                form.getForename(),
                form.getSurname(),
                actingAdminId,
                locale);
    }

    public Response delete(final long userId, final RydenUserDetails viewer) {
        userAccountDeletionService.deleteAccount(userId, viewer.getUserId());
        return Response.noContent().build();
    }

    private static URI userLocation(final UriInfo uriInfo, final long userId) {
        return uriInfo.getBaseUriBuilder()
                .path("users")
                .path(String.valueOf(userId))
                .build();
    }
}
