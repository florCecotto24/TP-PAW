package ar.edu.itba.paw.webapp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.models.dto.reservation.ReservationMessageAttachmentDto;
import ar.edu.itba.paw.models.util.media.ChatAttachmentKind;
import ar.edu.itba.paw.webapp.dto.rest.MessageAttachmentDto;

class MessageAttachmentDtoJsonTest {

    private final ObjectMapper objectMapper = new JacksonConfig().objectMapper();

    @Test
    void testTheKindOfAnAttachmentIsInLowercaseLikeTheOtherEnums() {
        // 1.Arrange
        final ReservationMessageAttachmentDto attachment =
                new ReservationMessageAttachmentDto(1L, "a.pdf", "application/pdf", 10L, ChatAttachmentKind.PDF);

        // 2.Act
        final MessageAttachmentDto dto = MessageAttachmentDto.fromInternal(attachment);

        // 3.Assert
        assertEquals("pdf", objectMapper.valueToTree(dto).get("kind").asText());
    }
}
