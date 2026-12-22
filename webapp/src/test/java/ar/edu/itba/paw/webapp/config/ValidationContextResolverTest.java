package ar.edu.itba.paw.webapp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.validation.ConstraintViolation;
import javax.validation.Validation;
import javax.validation.Validator;
import javax.validation.ValidatorFactory;

import org.glassfish.jersey.server.validation.ValidationConfig;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import ar.edu.itba.paw.webapp.controller.car.CarAvailabilityController;
import ar.edu.itba.paw.webapp.dto.rest.ValidationErrorDto;

class ValidationContextResolverTest {

    @Test
    void testAnInvalidQueryParameterIsNamedAsTheClientSendsIt() throws Exception {
        // 1.Arrange — listAvailabilities with only the start date invalid
        final ValidationConfig config = new ValidationContextResolver(new DefaultListableBeanFactory())
                .getContext(CarAvailabilityController.class);
        final ValidatorFactory factory = Validation.byDefaultProvider()
                .configure()
                .parameterNameProvider(config.getParameterNameProvider())
                .buildValidatorFactory();
        final Validator validator = factory.getValidator();
        final Method listAvailabilities = CarAvailabilityController.class.getMethod(
                "listAvailabilities", long.class, String.class, String.class, int.class, Integer.class);
        final Object[] arguments = {1L, "not-a-date", null, 1, null};

        // 2.Act
        final Set<ConstraintViolation<CarAvailabilityController>> violations =
                validator.forExecutables().validateParameters(
                        Mockito.mock(CarAvailabilityController.class), listAvailabilities, arguments);
        final List<ConstraintViolation<?>> asList = new ArrayList<>(violations);
        final ValidationErrorDto dto = ValidationErrorDto.fromConstraintViolations(asList, "invalid");

        // 3.Assert
        assertEquals(1, dto.getErrors().size());
        assertEquals("from", dto.getErrors().get(0).getField());
    }
}
