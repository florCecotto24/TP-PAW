package ar.edu.itba.paw.webapp.dto.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Set;

import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.user.User;

class UserContactDtoTest {

    @Test
    void testFromDeletedUserHasNoContactDetails() {
        // 1.Arrange
        final User user = deletedUser();

        // 2.Act
        final UserContactDto dto = UserContactDto.from(user, uriInfo());

        // 3.Assert
        assertTrue(dto.isDeleted());
        assertNull(dto.getEmail());
        assertNull(dto.getPhoneNumber());
        assertNull(dto.getCbu());
    }

    @Test
    void testFromDeletedUserAnnouncesOnlySelf() {
        // 1.Arrange
        final User user = deletedUser();

        // 2.Act
        final UserContactDto dto = UserContactDto.from(user, uriInfo());

        // 3.Assert
        assertEquals(Set.of("self"), LinkRelations.of(dto.getLinks()));
    }

    @Test
    void testFromLiveUserCarriesCbu() {
        // 1.Arrange
        final User user = User.builder()
                .id(42L)
                .email("ada@example.com")
                .forename("Ada")
                .surname("Lovelace")
                .cbu("0000003100010000000001")
                .build();

        // 2.Act
        final UserContactDto dto = UserContactDto.from(user, uriInfo());

        // 3.Assert
        assertEquals("0000003100010000000001", dto.getCbu());
    }

    @Test
    void testFromLiveUserKeepsEmailAndPhone() {
        // 1.Arrange
        final User user = User.builder()
                .id(42L)
                .email("ada@example.com")
                .forename("Ada")
                .surname("Lovelace")
                .phoneNumber("1155550000")
                .build();

        // 2.Act
        final UserContactDto dto = UserContactDto.from(user, uriInfo());

        // 3.Assert
        assertEquals("ada@example.com", dto.getEmail());
        assertEquals("1155550000", dto.getPhoneNumber());
    }

    @ParameterizedTest
    @CsvSource({"true, false", "false, true"})
    void testFromUserTellsWhichDocumentsAreValidated(final boolean license, final boolean identity) {
        // 1.Arrange
        final User user = User.builder()
                .id(42L)
                .email("ada@example.com")
                .forename("Ada")
                .surname("Lovelace")
                .licenseValidated(license)
                .identityValidated(identity)
                .build();

        // 2.Act
        final UserContactDto dto = UserContactDto.from(user, uriInfo());

        // 3.Assert
        assertEquals(license, dto.isLicenseValidated());
        assertEquals(identity, dto.isIdentityValidated());
    }

    @Test
    void testFromDeletedUserHasNothingValidated() {
        // 1.Arrange
        final User user = deletedUser();

        // 2.Act
        final UserContactDto dto = UserContactDto.from(user, uriInfo());

        // 3.Assert
        assertFalse(dto.isLicenseValidated());
        assertFalse(dto.isIdentityValidated());
    }

    @Test
    void testFromUserWithAPhotoSaysSo() {
        // 1.Arrange
        final User user = userWithAPhoto();

        // 2.Act
        final UserContactDto dto = UserContactDto.from(user, uriInfo());

        // 3.Assert
        assertTrue(dto.getHasProfilePicture());
    }

    @Test
    void testFromUserWithoutAPhotoSaysSoAndKeepsItsLink() {
        // 1.Arrange
        final User user = User.identities(42L, "ada@example.com", "Ada", "Lovelace");

        // 2.Act
        final UserContactDto dto = UserContactDto.from(user, uriInfo());

        // 3.Assert — the link is where the first photo is uploaded
        assertFalse(dto.getHasProfilePicture());
        assertEquals("http://localhost/webapp/api/users/42/profile-picture", dto.getLinks().getProfilePicture());
    }

    @Test
    void testFromDeletedUserHasNoPhoto() {
        // 1.Arrange
        final User user = userWithAPhoto();
        user.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), "unusable-hash");

        // 2.Act
        final UserContactDto dto = UserContactDto.from(user, uriInfo());

        // 3.Assert
        assertFalse(dto.getHasProfilePicture());
    }

    private static User userWithAPhoto() {
        return User.builder()
                .id(42L)
                .email("ada@example.com")
                .forename("Ada")
                .surname("Lovelace")
                .profilePicture(Image.identified(7L, "photo.jpg", "image/jpeg", new byte[] { 1 }))
                .build();
    }

    private static User deletedUser() {
        final User user = User.builder()
                .id(42L)
                .email("ada@example.com")
                .forename("Ada")
                .surname("Lovelace")
                .phoneNumber("1155550000")
                .cbu("0000003100010000000001")
                .licenseValidated(true)
                .identityValidated(true)
                .build();
        user.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), "unusable-hash");
        return user;
    }

    private static UriInfo uriInfo() {
        final UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/webapp/api/"));
        return uriInfo;
    }
}
