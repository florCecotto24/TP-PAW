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

    public UserDto() {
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

    public void setForename(final String forename) {
        this.forename = forename;
    }

    public String getSurname() {
        return surname;
    }

    public void setSurname(final String surname) {
        this.surname = surname;
    }

    public String getAbout() {
        return about;
    }

    public void setAbout(final String about) {
        this.about = about;
    }

    public String getMemberSince() {
        return memberSince;
    }

    public void setMemberSince(final String memberSince) {
        this.memberSince = memberSince;
    }

    public boolean isDeleted() {
        return deleted;
    }

    public void setDeleted(final boolean deleted) {
        this.deleted = deleted;
    }

    public boolean getHasProfilePicture() {
        return hasProfilePicture;
    }

    public void setHasProfilePicture(final boolean hasProfilePicture) {
        this.hasProfilePicture = hasProfilePicture;
    }

    public BigDecimal getRatingAsRider() {
        return ratingAsRider;
    }

    public void setRatingAsRider(final BigDecimal ratingAsRider) {
        this.ratingAsRider = ratingAsRider;
    }

    public BigDecimal getRatingAsOwner() {
        return ratingAsOwner;
    }

    public void setRatingAsOwner(final BigDecimal ratingAsOwner) {
        this.ratingAsOwner = ratingAsOwner;
    }

    public UserLinksDto getLinks() {
        return links;
    }

    public void setLinks(final UserLinksDto links) {
        this.links = links;
    }
}
