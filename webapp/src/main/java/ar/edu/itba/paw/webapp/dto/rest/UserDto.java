package ar.edu.itba.paw.webapp.dto.rest;

import java.math.BigDecimal;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.user.User;

/**
 * Public REST representation ({@code application/vnd.paw.user.v1+json}).
 * Fixed schema: never includes email, CBU, phone, role, blocked, email verification or KYC document flags.
 * A deleted account keeps its placeholder names and comes with {@code deleted = true}.
 */
public final class UserDto {

    private String forename;
    private String surname;
    private String about;
    private String memberSince;
    private boolean deleted;
    private boolean hasProfilePicture;
    private BigDecimal ratingAsRider;
    private BigDecimal ratingAsOwner;
    private UserLinksDto links;

    private UserDto() {
    }

    public static UserDto fromPublic(
            final User user,
            final UriInfo uriInfo,
            final BigDecimal ratingAsOwner,
            final BigDecimal ratingAsRider) {
        final UserDto dto = new UserDto();
        dto.forename = user.getForename();
        dto.surname = user.getSurname();
        dto.about = user.getAbout().orElse(null);
        dto.memberSince = user.getMemberSince().map(Object::toString).orElse(null);
        dto.deleted = user.isDeleted();
        dto.hasProfilePicture = !dto.deleted && user.getProfilePictureId().isPresent();
        dto.ratingAsOwner = ratingAsOwner;
        dto.ratingAsRider = ratingAsRider;
        dto.links = UserLinks.buildPublic(user, uriInfo);
        return dto;
    }

    public String getForename() {
        return forename;
    }

    public String getSurname() {
        return surname;
    }

    public String getAbout() {
        return about;
    }

    public String getMemberSince() {
        return memberSince;
    }

    public boolean isDeleted() {
        return deleted;
    }

    public boolean getHasProfilePicture() {
        return hasProfilePicture;
    }

    public BigDecimal getRatingAsRider() {
        return ratingAsRider;
    }

    public BigDecimal getRatingAsOwner() {
        return ratingAsOwner;
    }

    public UserLinksDto getLinks() {
        return links;
    }
}
