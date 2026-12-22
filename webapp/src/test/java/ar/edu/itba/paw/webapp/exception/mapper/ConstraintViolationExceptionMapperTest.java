package ar.edu.itba.paw.webapp.exception.mapper;

import java.util.Locale;
import java.util.Set;

import javax.validation.ConstraintViolation;
import javax.validation.ConstraintViolationException;
import javax.validation.Validation;
import javax.validation.Validator;
import javax.validation.constraints.NotBlank;
import javax.ws.rs.core.Response;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ValidationErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class ConstraintViolationExceptionMapperTest {

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    private static final Locale SPANISH = Locale.forLanguageTag("es");

    private final ConstraintViolationExceptionMapper mapper =
            new ConstraintViolationExceptionMapper(new LocaleMessages(messages()));

    private static StaticMessageSource messages() {
        final StaticMessageSource source = new StaticMessageSource();
        source.addMessage(MessageKeys.ERROR_VALIDATION_FAILED, SPANISH, "Algunos campos no son válidos.");
        return source;
    }

    @AfterEach
    void tearDown() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    void testAConstraintViolationIsA400ValidationError() {
        // 1.Arrange
        final ConstraintViolationException exception = new ConstraintViolationException(violationsOfABlankName());

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
        Assertions.assertEquals(ValidationErrorDto.mediaType(), response.getMediaType().toString());
    }

    @Test
    void testTheErrorNamesTheFieldAndNotTheWholePath() {
        // 1.Arrange
        final ConstraintViolationException exception = new ConstraintViolationException(violationsOfABlankName());

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        final ValidationErrorDto body = (ValidationErrorDto) response.getEntity();
        Assertions.assertEquals(1, body.getErrors().size());
        Assertions.assertEquals("name", body.getErrors().get(0).getField());
    }

    @Test
    void testTheMessageIsInTheLanguageOfTheRequest() {
        // 1.Arrange
        final ConstraintViolationException exception = new ConstraintViolationException(violationsOfABlankName());
        LocaleContextHolder.setLocale(SPANISH);

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals("Algunos campos no son válidos.", ((ValidationErrorDto) response.getEntity()).getMessage());
    }

    private static Set<ConstraintViolation<?>> violationsOfABlankName() {
        return Set.copyOf(VALIDATOR.validate(new Named("")));
    }

    private static final class Named {

        @NotBlank
        private final String name;

        private Named(final String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }
    }
}
