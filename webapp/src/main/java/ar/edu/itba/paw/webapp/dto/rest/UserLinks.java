package ar.edu.itba.paw.webapp.dto.rest;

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
    static LinksDto build(final User user, final UriInfo uriInfo) {
        if (user.isDeleted()) {
            return buildDeleted(user, uriInfo);
        }
        return LinksDto.ofSelf(RestUriUtils.userUri(uriInfo, user.getId()).toString())
                .withRelated(
                        "profilePicture",
                        RestUriUtils.userProfilePictureUri(uriInfo, user.getId()).toString())
                .withRelated("cars", RestUriUtils.userCarsUri(uriInfo, user.getId()).toString())
                .withRelated("reservations", RestUriUtils.userReservationsUri(uriInfo, user.getId()).toString())
                .withRelated("owned-reservations",
                        RestUriUtils.userOwnedReservationsUri(uriInfo, user.getId()).toString())
                .withRelated("favorites", RestUriUtils.userFavoritesUri(uriInfo, user.getId()).toString())
                .withRelated(
                        "favorite-cars", RestUriUtils.userFavoriteCarsUri(uriInfo, user.getId()).toString())
                .withRelated("reviews", RestUriUtils.userReviewsUri(uriInfo, user.getId()).toString());
    }

    /**
     * Public {@code user.v1} links: only affordances a third-party viewer may follow.
     * Private collections (favorites, reservations, …) stay on {@link #build}.
     */
    static LinksDto buildPublic(final User user, final UriInfo uriInfo) {
        if (user.isDeleted()) {
            return buildDeleted(user, uriInfo);
        }
        return LinksDto.ofSelf(RestUriUtils.userUri(uriInfo, user.getId()).toString())
                .withRelated(
                        "profilePicture",
                        RestUriUtils.userProfilePictureUri(uriInfo, user.getId()).toString())
                .withRelated("cars", RestUriUtils.userCarsUri(uriInfo, user.getId()).toString())
                .withRelated("reviews", RestUriUtils.userReviewsUri(uriInfo, user.getId()).toString());
    }

    /**
     * Minimal links for counterparty contact (no private user affordances). A deleted counterparty
     * has no profile picture, so only {@code self} is announced.
     */
    static LinksDto buildCounterparty(final User user, final UriInfo uriInfo) {
        if (user.isDeleted()) {
            return LinksDto.ofSelf(RestUriUtils.userUri(uriInfo, user.getId()).toString());
        }
        return LinksDto.ofSelf(RestUriUtils.userUri(uriInfo, user.getId()).toString())
                .withRelated(
                        "profilePicture",
                        RestUriUtils.userProfilePictureUri(uriInfo, user.getId()).toString());
    }

    /**
     * Links of a deleted account, in either representation: its row stays because reservations,
     * reviews and messages point to it, so {@code self} resolves and its cars and reviews are
     * still history. Its photo, documents and favorites are gone, so none is announced.
     */
    private static LinksDto buildDeleted(final User user, final UriInfo uriInfo) {
        return LinksDto.ofSelf(RestUriUtils.userUri(uriInfo, user.getId()).toString())
                .withRelated("cars", RestUriUtils.userCarsUri(uriInfo, user.getId()).toString())
                .withRelated("reviews", RestUriUtils.userReviewsUri(uriInfo, user.getId()).toString());
    }
}
