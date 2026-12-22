package ar.edu.itba.paw.webapp.dto.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.user.User;

class UserLinksTest {

    @ParameterizedTest
    @ValueSource(longs = { 7L, 8L })
    void testEachPhotoGivesItsOwnProfilePictureLink(final long imageId) {
        // 1.Arrange
        final User user = userWithPhoto(imageId);

        // 2.Act
        final UserLinksDto links = UserLinks.buildPublic(user, uriInfo());

        // 3.Assert
        assertEquals("http://localhost/webapp/api/users/42/profile-picture?v=" + imageId, links.getProfilePicture());
    }

    @Test
    void testWithoutAPhotoTheProfilePictureLinkHasNoVersion() {
        // 1.Arrange
        final User user = User.builder().id(42L).email("ada@example.com").forename("Ada").surname("Lovelace").build();

        // 2.Act
        final UserLinksDto links = UserLinks.buildContact(user, uriInfo());

        // 3.Assert
        assertEquals("http://localhost/webapp/api/users/42/profile-picture", links.getProfilePicture());
    }

    private static User userWithPhoto(final long imageId) {
        return User.builder()
                .id(42L)
                .email("ada@example.com")
                .forename("Ada")
                .surname("Lovelace")
                .profilePicture(Image.identified(imageId, "photo.jpg", "image/jpeg", new byte[] { 1 }))
                .build();
    }

    private static UriInfo uriInfo() {
        final UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/webapp/api/"));
        return uriInfo;
    }
}
