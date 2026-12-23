package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class MalformedJsonExceptionMapperTest {

    private JsonParseExceptionMapper parseMapper;
    private JsonMappingExceptionMapper mappingMapper;

    @BeforeEach
    void setUp() {
        final LocaleMessages messages = new LocaleMessages(new StaticMessageSource());
        parseMapper = new JsonParseExceptionMapper(messages);
        mappingMapper = new JsonMappingExceptionMapper(messages);
    }

    @Test
    void testASyntaxErrorIsABadRequest() {
        // 1.Arrange
        final JsonParseException exception = new JsonParseException(null, "Unexpected character at line 1");

        // 2.Act
        final Response response = parseMapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    }

    @Test
    void testATypeMismatchIsABadRequest() {
        // 1.Arrange
        final JsonMappingException exception = Assertions.assertThrows(JsonMappingException.class,
                () -> new ObjectMapper().readValue("\"abc\"", Long.class));

        // 2.Act
        final Response response = mappingMapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    }

    @Test
    void testATextOverTheReadLimitIsABadRequest() {
        // 1.Arrange
        final ObjectMapper limited = new ObjectMapper(JsonFactory.builder()
                .streamReadConstraints(StreamReadConstraints.builder().maxStringLength(5).build())
                .build());
        final JsonMappingException exception = Assertions.assertThrows(JsonMappingException.class,
                () -> limited.readValue("{\"name\":\"too long\"}", NameForm.class));

        // 2.Act
        final Response response = mappingMapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    }

    @Test
    void testAFailureWhileWritingTheResponseIsAnInternalError() {
        // 1.Arrange
        final JsonMappingException exception = Assertions.assertThrows(JsonMappingException.class,
                () -> new ObjectMapper().writeValueAsString(new BrokenDto()));

        // 2.Act
        final Response response = mappingMapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), response.getStatus());
    }

    @Test
    void testTheAnswerIsAnErrorDtoWithTheMalformedJsonCode() {
        // 1.Arrange
        final JsonParseException exception = new JsonParseException(null, "Unexpected character at line 1");

        // 2.Act
        final Response response = parseMapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(MessageKeys.ERROR_MALFORMED_JSON, ((ErrorDto) response.getEntity()).getCode());
        Assertions.assertEquals(ErrorDto.mediaType(), response.getMediaType().toString());
    }

    @Test
    void testTheJacksonMessageIsNeverExposed() {
        // 1.Arrange
        final JsonMappingException exception = Assertions.assertThrows(JsonMappingException.class,
                () -> new ObjectMapper().readValue("\"abc\"", Long.class));

        // 2.Act
        final ErrorDto body = (ErrorDto) mappingMapper.toResponse(exception).getEntity();

        // 3.Assert
        Assertions.assertFalse(body.getMessage().contains("java.lang"));
    }

    private static final class NameForm {
        public void setName(final String name) {
            // Only the binding matters.
        }
    }

    private static final class BrokenDto {
        public String getName() {
            throw new IllegalStateException("not loaded");
        }
    }
}
