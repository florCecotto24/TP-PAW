package ar.edu.itba.paw.webapp.dto.rest;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.user.User;

/**
 * Contact representation of a user, readable by whoever shares a reservation with them, themselves or an admin.
 * It carries the {@code cbu} too: the rider pays the owner to it, and the owner refunds the rider to it.
 * It also tells whether an admin validated their license and identity documents, never the documents themselves.
 * A deleted account has no contact details: {@code email}, {@code phoneNumber} and {@code cbu} are null, and
 * nothing of it is validated.
 */
public final class UserContactDto {

    private String forename;
    private String surname;
    private String email;
    private String phoneNumber;
    private String cbu;
    private boolean licenseValidated;
    private boolean identityValidated;
    private boolean deleted;
    private boolean hasProfilePicture;
    private UserLinksDto links;

    public UserContactDto() {
    }

    public static UserContactDto from(final User user, final UriInfo uriInfo) {
        final UserContactDto dto = new UserContactDto();
        dto.forename = user.getForename();
        dto.surname = user.getSurname();
        dto.deleted = user.isDeleted();
        dto.hasProfilePicture = !dto.deleted && user.getProfilePictureId().isPresent();
        // The stored address of a deleted account is a reserved placeholder, never a way to reach it.
        dto.email = dto.deleted ? null : user.getEmail();
        dto.phoneNumber = dto.deleted ? null : user.getPhoneNumber().orElse(null);
        dto.cbu = dto.deleted ? null : user.getCbu().orElse(null);
        dto.licenseValidated = !dto.deleted && user.isLicenseValidated();
        dto.identityValidated = !dto.deleted && user.isIdentityValidated();
        dto.links = UserLinks.buildContact(user, uriInfo);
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

    public String getEmail() {
        return email;
    }

    public void setEmail(final String email) {
        this.email = email;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(final String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public String getCbu() {
        return cbu;
    }

    public void setCbu(final String cbu) {
        this.cbu = cbu;
    }

    public boolean isLicenseValidated() {
        return licenseValidated;
    }

    public void setLicenseValidated(final boolean licenseValidated) {
        this.licenseValidated = licenseValidated;
    }

    public boolean isIdentityValidated() {
        return identityValidated;
    }

    public void setIdentityValidated(final boolean identityValidated) {
        this.identityValidated = identityValidated;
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

    public UserLinksDto getLinks() {
        return links;
    }

    public void setLinks(final UserLinksDto links) {
        this.links = links;
    }
}
