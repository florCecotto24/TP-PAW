package ar.edu.itba.paw.webapp.exception.mapper;

import java.util.Set;

import javax.validation.ConstraintViolation;
import javax.validation.ConstraintViolationException;
import javax.validation.Validation;
import javax.validation.Validator;
import javax.validation.constraints.NotBlank;
import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.webapp.dto.rest.ValidationErrorDto;

class ConstraintViolationExceptionMapperTest {

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    private final ConstraintViolationExceptionMapper mapper = new ConstraintViolationExceptionMapper();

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
