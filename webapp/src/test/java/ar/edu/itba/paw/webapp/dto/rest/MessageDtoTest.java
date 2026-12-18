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

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.reservation.ReservationMessageDto;

class MessageDtoTest {

    private static final OffsetDateTime CREATED_AT = OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC);

    @Test
    void testFromDtoOfDeletedSenderMarksSenderDeleted() {
        // 1.Arrange
        final ReservationMessageDto message = new ReservationMessageDto(
                9L, 1L, 2L, User.DELETED_FORENAME, User.DELETED_SURNAME, true, "hello", CREATED_AT, null, false);

        // 2.Act
        final MessageDto dto = MessageDto.fromDto(message, uriInfo());

        // 3.Assert
        assertTrue(dto.isSenderDeleted());
    }

    @Test
    void testFromDtoOfLiveSenderLeavesSenderDeletedFalse() {
        // 1.Arrange
        final ReservationMessageDto message = new ReservationMessageDto(
                9L, 1L, 2L, "Ada", "Lovelace", false, "hello", CREATED_AT, null, false);

        // 2.Act
        final MessageDto dto = MessageDto.fromDto(message, uriInfo());

        // 3.Assert
        assertFalse(dto.isSenderDeleted());
    }

    private static UriInfo uriInfo() {
        final UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/webapp/api/"));
        return uriInfo;
    }
}
