package ar.edu.itba.paw.webapp.dto.rest;

import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/** Shared hypermedia links for user representations. */
final class UserLinks {

    private UserLinks() {
    }

    /**
     * Full affordances for {@code user.private} (self/admin). Includes private
     * collections and the favorites membership URI template.
     */
    static UserLinksDto build(final User user, final UriInfo uriInfo) {
        if (user.isDeleted()) {
            return buildDeleted(user, uriInfo);
        }
        return UserLinksDto.ofSelf(RestUriUtils.userUri(uriInfo, user.getId()).toString())
                .withProfilePicture(profilePictureUri(user, uriInfo))
                .withCars(RestUriUtils.userCarsUri(uriInfo, user.getId()).toString())
                .withOwnedCars(RestUriUtils.userOwnedCarsUri(uriInfo, user.getId()).toString())
                .withReservations(RestUriUtils.userReservationsUri(uriInfo, user.getId()).toString())
                .withOwnedReservations(RestUriUtils.userOwnedReservationsUri(uriInfo, user.getId()).toString())
                .withFavorites(RestUriUtils.userFavoritesUri(uriInfo, user.getId()).toString())
                .withFavoriteCars(RestUriUtils.userFavoriteCarsUri(uriInfo, user.getId()).toString())
                .withReviews(RestUriUtils.userReviewsUri(uriInfo, user.getId()).toString());
    }

    /**
     * Public {@code user.v1} links: only affordances a third-party viewer may follow.
     * Private collections (favorites, reservations, …) stay on {@link #build}.
     */
    static UserLinksDto buildPublic(final User user, final UriInfo uriInfo) {
        if (user.isDeleted()) {
            return buildDeleted(user, uriInfo);
        }
        return UserLinksDto.ofSelf(RestUriUtils.userUri(uriInfo, user.getId()).toString())
                .withProfilePicture(profilePictureUri(user, uriInfo))
                .withCars(RestUriUtils.userCarsUri(uriInfo, user.getId()).toString())
                .withReviews(RestUriUtils.userReviewsUri(uriInfo, user.getId()).toString());
    }

    /**
     * Minimal links for {@code user.contact} (no private user affordances). A deleted account
     * has no profile picture, so only {@code self} is announced.
     */
    static UserLinksDto buildContact(final User user, final UriInfo uriInfo) {
        if (user.isDeleted()) {
            return UserLinksDto.ofSelf(RestUriUtils.userUri(uriInfo, user.getId()).toString());
        }
        return UserLinksDto.ofSelf(RestUriUtils.userUri(uriInfo, user.getId()).toString())
                .withProfilePicture(profilePictureUri(user, uriInfo));
    }

    /**
     * The photo's URL carries the current image as its version, so a new photo is a new URL and no cache
     * (the browser's or the SPA's) keeps showing the old one. Without a photo, the bare URL.
     */
    private static String profilePictureUri(final User user, final UriInfo uriInfo) {
        final UriBuilder uri = UriBuilder.fromUri(RestUriUtils.userProfilePictureUri(uriInfo, user.getId()));
        user.getProfilePictureId().ifPresent(imageId -> uri.queryParam("v", imageId));
        return uri.build().toString();
    }

    /**
     * Links of a deleted account, in either representation: its row stays because reservations,
     * reviews and messages point to it, so {@code self} resolves and its cars and reviews are
     * still history. Its photo, documents and favorites are gone, so none is announced.
     */
    private static UserLinksDto buildDeleted(final User user, final UriInfo uriInfo) {
        return UserLinksDto.ofSelf(RestUriUtils.userUri(uriInfo, user.getId()).toString())
                .withCars(RestUriUtils.userCarsUri(uriInfo, user.getId()).toString())
                .withReviews(RestUriUtils.userReviewsUri(uriInfo, user.getId()).toString());
    }
}
