package ar.edu.itba.paw.webapp.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

/** {@code GET /api/config}: the limits the SPA reads, public, and nothing of the server's secrets. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long",
        "app.reservation.review-auto-skip-days=9"
})
class ClientConfigHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String JWT_SECRET = "smoke-test-jwt-secret-at-least-32-bytes-long";
    private static final String OTP_PEPPER = "smoke-test-otp-pepper-at-least-32-bytes-long";
    private static final String MAIL_PASSWORD = "smoke-test-not-used";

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

    @Test
    void testAnonymousGetsTheConfigInItsVendorMediaType() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get("/config", VndMediaType.CLIENT_CONFIG_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(VndMediaType.CLIENT_CONFIG_V1_JSON, response.getContentType().split(";")[0]);
    }

    @Test
    void testTheConfigLinksToItself() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode config = json(api.get("/config", VndMediaType.CLIENT_CONFIG_V1_JSON, null));

        // 3.Assert
        assertTrue(config.path("links").path("self").asText().endsWith("/api/config"), config::toString);
    }

    @Test
    void testTheConfigCarriesEverySectionOfLimits() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode config = json(api.get("/config", VndMediaType.CLIENT_CONFIG_V1_JSON, null));

        // 3.Assert
        for (final String section : new String[] {"car", "upload", "money", "user", "chat", "review", "listing"}) {
            assertTrue(config.path(section).isObject(), section);
        }
    }

    @Test
    void testTheConfigCarriesTheTopLevelLimitsTheSpaNeeds() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode config = json(api.get("/config", VndMediaType.CLIENT_CONFIG_V1_JSON, null));

        // 3.Assert
        assertEquals(22, config.path("cbuRequiredDigits").asInt());
        assertTrue(config.path("maxBillableDays").asInt() > 0, config::toString);
        assertTrue(config.path("pickupLeadHours").asInt() >= 0, config::toString);
        assertFalse(config.path("supportEmail").asText().isBlank());
    }

    @Test
    void testTheConfigCarriesTheReviewWindowOfTheServer() throws Exception {
        // 1.Arrange — app.reservation.review-auto-skip-days=9 in the properties of this test

        // 2.Act
        final JsonNode review = json(api.get("/config", VndMediaType.CLIENT_CONFIG_V1_JSON, null)).path("review");

        // 3.Assert
        assertEquals(9, review.path("autoSkipDays").asInt(-1), review::toString);
    }

    @Test
    void testTheConfigDoesNotCarryTheServerSecrets() throws Exception {
        // 1.Arrange — secrets set by the properties of this test

        // 2.Act
        final String body = api.get("/config", VndMediaType.CLIENT_CONFIG_V1_JSON, null).getContentAsString();

        // 3.Assert
        assertFalse(body.contains(JWT_SECRET));
        assertFalse(body.contains(OTP_PEPPER));
        assertFalse(body.contains(MAIL_PASSWORD));
    }

    @Test
    void testAnotherMediaTypeIsNotAcceptable() throws Exception {
        // 1.Arrange — the config only has one representation

        // 2.Act
        final MockHttpServletResponse response = api.get("/config", VndMediaType.USER_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_ACCEPTABLE, response.getStatus());
    }

    @Test
    void testTheConfigCannotBeReplaced() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.put(
                "/config", VndMediaType.CLIENT_CONFIG_V1_JSON, "{}", VndMediaType.CLIENT_CONFIG_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_METHOD_NOT_ALLOWED, response.getStatus());
    }

    private static JsonNode json(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsByteArray());
    }
}
