package ar.edu.itba.paw.webapp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.validation.ConstraintViolation;
import javax.validation.Validation;
import javax.validation.Validator;
import javax.validation.ValidatorFactory;
import javax.ws.rs.QueryParam;

import org.glassfish.jersey.server.validation.ValidationConfig;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import ar.edu.itba.paw.webapp.controller.car.CarController;
import ar.edu.itba.paw.webapp.dto.rest.ValidationErrorDto;

class ValidationContextResolverTest {

    @Test
    void testAnInvalidQueryParameterIsNamedAsTheClientSendsIt() throws Exception {
        // 1.Arrange — listCars with only the category invalid
        final ValidationConfig config =
                new ValidationContextResolver(new DefaultListableBeanFactory()).getContext(CarController.class);
        final ValidatorFactory factory = Validation.byDefaultProvider()
                .configure()
                .parameterNameProvider(config.getParameterNameProvider())
                .buildValidatorFactory();
        final Validator validator = factory.getValidator();
        final Method listCars = listCars();
        final Object[] arguments = new Object[listCars.getParameterCount()];
        arguments[1] = 1;
        for (int i = 0; i < listCars.getParameterCount(); i++) {
            if (listCars.getParameterTypes()[i] == List.class) {
                arguments[i] = List.of();
            }
            if (listCars.getParameterTypes()[i] == boolean.class) {
                arguments[i] = false;
            }
        }
        arguments[indexOfCategory(listCars)] = List.of("not-a-type");

        // 2.Act
        final Set<ConstraintViolation<CarController>> violations =
                validator.forExecutables().validateParameters(Mockito.mock(CarController.class), listCars, arguments);
        final List<ConstraintViolation<?>> asList = new ArrayList<>(violations);
        final ValidationErrorDto dto = ValidationErrorDto.fromConstraintViolations(asList, "invalid");

        // 3.Assert
        assertEquals(1, dto.getErrors().size());
        assertEquals("category", dto.getErrors().get(0).getField());
    }

    private static Method listCars() {
        for (final Method method : CarController.class.getMethods()) {
            if (method.getName().equals("listCars")) {
                return method;
            }
        }
        throw new IllegalStateException();
    }

    private static int indexOfCategory(final Method method) {
        final Parameter[] parameters = method.getParameters();
        for (int i = 0; i < parameters.length; i++) {
            final QueryParam query = parameters[i].getAnnotation(QueryParam.class);
            if (query != null && query.value().equals("category")) {
                return i;
            }
        }
        throw new IllegalStateException();
    }
}
