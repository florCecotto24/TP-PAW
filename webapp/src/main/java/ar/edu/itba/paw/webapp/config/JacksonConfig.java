package ar.edu.itba.paw.webapp.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/** Shared Jackson setup for REST JSON payloads (ISO-8601 dates, not epoch numbers; a text field takes only text). */
@Configuration
public class JacksonConfig {

    @Bean
    public ObjectMapper objectMapper() {
        final ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        // Jackson would otherwise turn {"name": false} into the text "false".
        objectMapper.coercionConfigFor(LogicalType.Textual)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail);
        // A number with decimals in an integer field is a client error, not a value to truncate.
        objectMapper.disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
        return objectMapper;
    }

    // A bean method instead of @Component: this package is not in the @ComponentScan of WebConfig, and without a Spring bean
    // Jersey creates its own instance and logs a warning on every start.
    @Bean
    public JacksonContextResolver jacksonContextResolver(final ObjectMapper objectMapper) {
        return new JacksonContextResolver(objectMapper);
    }
}
