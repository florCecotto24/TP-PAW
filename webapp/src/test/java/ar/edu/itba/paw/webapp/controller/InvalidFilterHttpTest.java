package ar.edu.itba.paw.webapp.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.web.context.WebApplicationContext;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;

/** A filter the API does not know is a 400 from the client, never a 500. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class InvalidFilterHttpTest {

    @Autowired
    private WebApplicationContext applicationContext;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;
    @Autowired
    @Qualifier("rydenLocaleFilter")
    private Filter rydenLocaleFilter;

    private ApiHttpClient api;

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
    }

    @ParameterizedTest
    @CsvSource({
            "category, spaceship",
            "transmission, pedals",
            "powertrain, steam",
            "flexible, yes",
            "from, 2026-13-40",
            "page, abc"
    })
    void testAnUnknownFilterValueIsABadRequest(final String name, final String value) throws Exception {
        // 1.Arrange — no session; the car list is public

        // 2.Act
        final MockHttpServletResponse response = api.get("/cars", VndMediaType.CAR_SUMMARY_LIST_V1_JSON, null,
                request -> request.setQueryString(name + "=" + value));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus(), name);
    }

    @Test
    void testAPageBelowOneNamesItsErrorInTheLanguageOfTheRequest() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.get("/cars", VndMediaType.CAR_SUMMARY_LIST_V1_JSON, null,
                request -> {
                    request.setQueryString("page=0");
                    request.addHeader("Accept-Language", "es");
                });

        // 3.Assert
        final JsonNode error = new ObjectMapper().readTree(response.getContentAsString(StandardCharsets.UTF_8));
        assertEquals("error.invalidPage", error.path("code").asText());
        assertEquals("La página tiene que ser 1 o mayor.", error.path("message").asText());
    }
}
