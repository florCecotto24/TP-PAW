package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import javax.validation.ConstraintViolation;
import javax.validation.ConstraintViolationException;
import javax.validation.Validation;
import javax.validation.Validator;

import org.junit.jupiter.api.Test;
import org.springframework.validation.Errors;

import ar.edu.itba.paw.webapp.dto.rest.ValidationErrorDto;

class FormValidationSupportTest {

    private static final class Form {
        private String modelName;

        public String getModelName() {
            return modelName;
        }
    }

    private static final class RejectingValidator implements org.springframework.validation.Validator {
        @Override
        public boolean supports(final Class<?> clazz) {
            return Form.class.isAssignableFrom(clazz);
        }

        @Override
        public void validate(final Object target, final Errors errors) {
            errors.rejectValue("modelName", "validation.model.notBlank", "Model is required");
        }
    }

    private static ConstraintViolation<?> thrownViolation() {
        final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        final FormValidationSupport support = new FormValidationSupport(validator, List.of(new RejectingValidator()));
        final ConstraintViolationException thrown =
                assertThrows(ConstraintViolationException.class, () -> support.validate(new Form()));
        return thrown.getConstraintViolations().iterator().next();
    }

    @Test
    void testSpringValidatorViolationPathIsTheFieldName() {
        // 1.Arrange — a form the Spring validator rejects

        // 2.Act
        final ConstraintViolation<?> violation = thrownViolation();

        // 3.Assert
        assertEquals("modelName", violation.getPropertyPath().toString());
        assertEquals("modelName", violation.getPropertyPath().iterator().next().getName());
    }

    @Test
    void testValidationErrorBodyNamesTheFieldTheClientSent() {
        // 1.Arrange
        final ConstraintViolation<?> violation = thrownViolation();

        // 2.Act
        final ValidationErrorDto dto = ValidationErrorDto.fromConstraintViolations(List.of(violation));

        // 3.Assert
        assertEquals(1, dto.getErrors().size());
        assertEquals("modelName", dto.getErrors().get(0).getField());
    }
}
