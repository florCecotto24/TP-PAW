package ar.edu.itba.paw.webapp.config;

import java.lang.annotation.Annotation;
import java.lang.reflect.Type;

import javax.ws.rs.ext.ParamConverter;
import javax.ws.rs.ext.ParamConverterProvider;
import javax.ws.rs.ext.Provider;

/**
 * Boolean params take {@code true} or {@code false} in any case. Jersey alone reads every other text as
 * {@code false}, which answers a filter with its opposite; here it is rejected like any other unreadable param.
 */
@Provider
public final class BooleanParamConverterProvider implements ParamConverterProvider {

    private static final ParamConverter<Boolean> STRICT_BOOLEAN = new ParamConverter<>() {
        @Override
        public Boolean fromString(final String value) {
            if (value == null) {
                return null;
            }
            if ("true".equalsIgnoreCase(value)) {
                return Boolean.TRUE;
            }
            if ("false".equalsIgnoreCase(value)) {
                return Boolean.FALSE;
            }
            // Not an IllegalArgumentException: Jersey answers that one with the default value of the param.
            throw new IllegalStateException("Not a boolean");
        }

        @Override
        public String toString(final Boolean value) {
            return String.valueOf(value);
        }
    };

    @Override
    @SuppressWarnings("unchecked")
    public <T> ParamConverter<T> getConverter(
            final Class<T> rawType, final Type genericType, final Annotation[] annotations) {
        return rawType == Boolean.class || rawType == boolean.class ? (ParamConverter<T>) STRICT_BOOLEAN : null;
    }
}
