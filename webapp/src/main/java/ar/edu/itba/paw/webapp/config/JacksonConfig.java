package ar.edu.itba.paw.webapp.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/** Shared Jackson setup for REST JSON payloads (ISO-8601 dates, not epoch numbers). */
@Configuration
public class JacksonConfig {

    @Bean
    public ObjectMapper objectMapper() {
        final ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        return objectMapper;
    }

    // A bean method instead of @Component: this package is not in the @ComponentScan of WebConfig, and without a Spring bean
    // Jersey creates its own instance and logs a warning on every start.
    @Bean
    public JacksonContextResolver jacksonContextResolver(final ObjectMapper objectMapper) {
        return new JacksonContextResolver(objectMapper);
    }
}
