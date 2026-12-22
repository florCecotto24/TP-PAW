package ar.edu.itba.paw.webapp.controller.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.web.context.WebApplicationContext;

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** {@code GET /neighborhoods}: the catalog comes in pages, as every collection. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class NeighborhoodListHttpTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private DataSource dataSource;
    @Autowired
    private WebApplicationContext applicationContext;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;
    @Autowired
    @Qualifier("rydenLocaleFilter")
    private Filter rydenLocaleFilter;

    private JdbcTemplate jdbcTemplate;
    private ApiHttpClient api;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
    }

    @Test
    void testAPageHasNoMoreThanItsSize() throws Exception {
        // 1.Arrange — the seed has more than two neighborhoods

        // 2.Act
        final MockHttpServletResponse response = list(1);

        // 3.Assert
        assertEquals(2, JSON.readTree(response.getContentAsByteArray()).size());
    }

    @Test
    void testAPageCountsTheWholeCatalog() throws Exception {
        // 1.Arrange
        final String expectedTotal =
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM neighborhoods", String.class);

        // 2.Act
        final MockHttpServletResponse response = list(1);

        // 3.Assert
        assertEquals(expectedTotal, response.getHeader("X-Total-Count"));
    }

    @Test
    void testAPageLinksTheNextOne() throws Exception {
        // 1.Arrange — the seed has more than two neighborhoods

        // 2.Act
        final MockHttpServletResponse response = list(1);

        // 3.Assert
        assertTrue(
                response.getHeaders("Link").stream().anyMatch(link -> link.contains("rel=\"next\"")),
                String.valueOf(response.getHeaders("Link")));
    }

    @Test
    void testAPagePastTheEndIsEmpty() throws Exception {
        // 1.Arrange — far fewer neighborhoods than that

        // 2.Act
        final MockHttpServletResponse response = list(9999);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    private MockHttpServletResponse list(final int page) throws Exception {
        return api.get(
                "/neighborhoods",
                VndMediaType.NEIGHBORHOOD_LIST_V1_JSON,
                null,
                request -> {
                    request.setQueryString("page=" + page + "&pageSize=2");
                    request.setParameter("page", String.valueOf(page));
                    request.setParameter("pageSize", "2");
                });
    }
}
