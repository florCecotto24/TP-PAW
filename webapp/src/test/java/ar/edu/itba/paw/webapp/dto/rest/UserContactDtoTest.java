package ar.edu.itba.paw.webapp.dto.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    private static User deletedUser() {
        final User user = User.builder()
                .id(42L)
                .email("ada@example.com")
                .forename("Ada")
                .surname("Lovelace")
                .phoneNumber("1155550000")
                .cbu("0000003100010000000001")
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
