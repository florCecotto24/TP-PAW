package ar.edu.itba.paw.webapp.dto.rest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.user.User;

class UserDtoTest {

    @Test
    void testFromUserWithAPhotoSaysSo() {
        // 1.Arrange
        final User user = userWithAPhoto();

        // 2.Act
        final UserDto dto = UserDto.fromPublic(user, uriInfo(), null, null);

        // 3.Assert
        assertTrue(dto.getHasProfilePicture());
    }

    @Test
    void testFromUserWithoutAPhotoSaysSo() {
        // 1.Arrange
        final User user = User.identities(42L, "ada@example.com", "Ada", "Lovelace");

        // 2.Act
        final UserDto dto = UserDto.fromPublic(user, uriInfo(), null, null);

        // 3.Assert
        assertFalse(dto.getHasProfilePicture());
    }

    @Test
    void testFromDeletedUserHasNoPhoto() {
        // 1.Arrange
        final User user = userWithAPhoto();
        user.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), "unusable-hash");

        // 2.Act
        final UserDto dto = UserDto.fromPublic(user, uriInfo(), null, null);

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

    private static UriInfo uriInfo() {
        final UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/webapp/api/"));
        return uriInfo;
    }
}
