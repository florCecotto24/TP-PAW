package ar.edu.itba.paw.webapp.support;

import java.io.IOException;
import java.io.InputStream;

import javax.ws.rs.NotFoundException;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.util.RestUriUtils;
import ar.edu.itba.paw.webapp.form.user.ProfilePictureRestForm;

/**
 * HTTP binding for {@code /users/{id}/profile-picture}: download, upload, clear.
 */
@Component
public final class UserProfilePictureHttpSupport {

    private final UserService userService;
    private final BinaryPayloadSupport binaryPayloadSupport;
    private final UploadLimitResolver uploadLimitResolver;
    private final FormValidationSupport formValidationSupport;

    @Autowired
    public UserProfilePictureHttpSupport(
            final UserService userService,
            final BinaryPayloadSupport binaryPayloadSupport,
            final UploadLimitResolver uploadLimitResolver,
            final FormValidationSupport formValidationSupport) {
        this.userService = userService;
        this.binaryPayloadSupport = binaryPayloadSupport;
        this.uploadLimitResolver = uploadLimitResolver;
        this.formValidationSupport = formValidationSupport;
    }

    /**
     * Profile picture bytes; {@code size} picks a reduced copy ({@code null}: the original). {@code version}
     * is the {@code v} of {@code links.profilePicture}: only when it names the current photo are the bytes
     * cached without revalidating, because the URL without it, or with an old one, serves the next photo too.
     */
    public Response download(
            final long userId, final ImageSize size, final String version, final Request request) {
        return userService.findProfilePictureContent(userId, size)
                .map(content -> isCurrentVersion(userId, version)
                        ? CacheableBinaryResponses.versioned(request, content)
                        : CacheableBinaryResponses.of(request, content))
                .orElseThrow(NotFoundException::new);
    }

    private boolean isCurrentVersion(final long userId, final String version) {
        return version != null
                && userService.getUserById(userId)
                        .flatMap(User::getProfilePictureId)
                        .filter(imageId -> version.equals(String.valueOf(imageId)))
                        .isPresent();
    }

    /** {@code 201} when the user had no picture, {@code 204} when it replaced one. */
    public Response upload(
            final long userId, final InputStream body, final HttpHeaders httpHeaders, final UriInfo uriInfo)
            throws IOException {
        final byte[] bytes = binaryPayloadSupport.readValidatedBody(body, uploadLimitResolver.image());
        final String contentType = httpHeaders.getMediaType() != null
                ? httpHeaders.getMediaType().toString()
                : MediaType.APPLICATION_OCTET_STREAM;
        formValidationSupport.validate(ProfilePictureRestForm.of(bytes, contentType));
        final boolean created = userService.updateProfilePicture(userId, "profile-picture", contentType, bytes);
        return BinaryContentResponses.stored(created, RestUriUtils.userProfilePictureUri(uriInfo, userId));
    }

    public Response delete(final long userId) {
        userService.clearProfilePicture(userId);
        return Response.noContent().build();
    }
}
