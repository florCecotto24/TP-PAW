package ar.edu.itba.paw.webapp.config;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.form.car.CarCreateForm;

class JacksonConfigTest {

    private final ObjectMapper objectMapper = new JacksonConfig().objectMapper();

    @Test
    void testAYearWithDecimalsIsNotTruncated() {
        // 1.Arrange
        final String body = "{\"year\": 2020.9}";

        // 2.Act / 3.Assert
        assertThrows(JsonMappingException.class, () -> objectMapper.readValue(body, CarCreateForm.class));
    }
}
