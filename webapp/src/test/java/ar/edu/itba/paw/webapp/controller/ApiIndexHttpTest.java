package ar.edu.itba.paw.webapp.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.BeanParam;
import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.GET;
import javax.ws.rs.PATCH;
import javax.ws.rs.POST;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;

import org.glassfish.jersey.media.multipart.FormDataParam;
import org.glassfish.jersey.server.ResourceConfig;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.web.context.WebApplicationContext;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;

/** {@code GET /api/}: the entry point is public and links to every top-level collection. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ApiIndexHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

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
    void testAnonymousGetsTheIndexInItsVendorMediaType() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get("/", VndMediaType.API_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(VndMediaType.API_V1_JSON, response.getContentType().split(";")[0]);
    }

    @Test
    void testTheIndexLinksToItselfAndToEveryCollection() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode links = json(api.get("/", VndMediaType.API_V1_JSON, null)).path("links");

        // 3.Assert
        assertTrue(links.path("self").asText().endsWith("/api/"), links::toString);
        for (final String rel : new String[] {"config", "users", "cars", "reservations", "reviews", "brands",
                "neighborhoods"}) {
            assertTrue(links.path(rel).asText().endsWith("/api/" + rel), rel);
        }
    }

    @Test
    void testTheIndexDescribesTheQueryParametersOfTheUsersCollection() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode users = json(api.get("/", VndMediaType.API_V1_JSON, null)).path("resources").path("users");

        // 3.Assert
        assertTrue(users.path("href").asText().endsWith("/api/users"));
        assertTrue(users.path("itemTemplate").asText().endsWith("/api/users/{id}"), users::toString);
        assertTrue(users.path("queryParams").toString().contains("\"email\""), users::toString);
    }

    @ParameterizedTest
    @ValueSource(strings = {"users", "cars", "reservations", "reviews", "brands", "neighborhoods"})
    void testEveryCollectionAnnouncesTheTemplateOfItsItems(final String collection) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode resource =
                json(api.get("/", VndMediaType.API_V1_JSON, null)).path("resources").path(collection);

        // 3.Assert
        assertTrue(resource.path("itemTemplate").asText().endsWith("/api/" + collection + "/{id}"),
                resource::toString);
    }

    @ParameterizedTest
    @ValueSource(strings = {"users", "cars", "reservations", "reviews", "brands", "neighborhoods"})
    void testEveryCollectionAnnouncesItsPaging(final String collection) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode queryParams = json(api.get("/", VndMediaType.API_V1_JSON, null))
                .path("resources").path(collection).path("queryParams");

        // 3.Assert
        assertTrue(queryParams.toString().contains("\"page\",\"pageSize\""), queryParams::toString);
    }

    @ParameterizedTest
    @MethodSource("servedPaths")
    void testEveryServedPathAnnouncesTheTypesItCanBeReadIn(final String path) throws Exception {
        // 1.Arrange
        final Set<String> served = values(path, GET.class, method -> method.getAnnotation(Produces.class).value());

        // 2.Act
        final JsonNode resources = json(api.get("/", VndMediaType.API_V1_JSON, null)).path("resources");

        // 3.Assert
        final Set<String> announced = new TreeSet<>(textValues(at(resources, path).path("representations")));
        announced.addAll(textValues(withItemsAt(resources, path).path("itemRepresentations")));
        assertEquals(served, announced);
    }

    @ParameterizedTest
    @MethodSource("servedPaths")
    void testEveryServedPathAnnouncesTheBodyTypesItsControllerTakes(final String path) throws Exception {
        // 1.Arrange
        final Set<String> takenByPost = values(path, POST.class, ApiIndexHttpTest::consumes);
        final Set<String> takenByPut = values(path, PUT.class, ApiIndexHttpTest::consumes);
        final Set<String> takenByPatch = values(path, PATCH.class, ApiIndexHttpTest::consumes);

        // 2.Act
        final JsonNode resources = json(api.get("/", VndMediaType.API_V1_JSON, null)).path("resources");

        // 3.Assert
        assertEquals(takenByPost, textValues(at(resources, path).path("accepts").path("POST")));
        assertEquals(takenByPut, textValues(at(resources, path).path("accepts").path("PUT")));
        assertEquals(takenByPatch, textValues(withItemsAt(resources, path).path("accepts").path("PATCH")));
    }

    @ParameterizedTest
    @MethodSource("servedPaths")
    void testEveryServedPathAnnouncesTheFormPartsItsControllerTakes(final String path) throws Exception {
        // 1.Arrange
        final Set<String> parts = values(path, POST.class, ApiIndexHttpTest::formParts);

        // 2.Act
        final JsonNode resources = json(api.get("/", VndMediaType.API_V1_JSON, null)).path("resources");

        // 3.Assert
        final Set<String> announced = new TreeSet<>();
        at(resources, path).path("formParts").fieldNames().forEachRemaining(announced::add);
        assertEquals(parts, announced);
    }

    @ParameterizedTest
    @MethodSource("servedPaths")
    void testEveryServedPathAnnouncesItsQueryParameters(final String path) throws Exception {
        // 1.Arrange
        final Set<String> queryParams = values(path, GET.class, ApiIndexHttpTest::queryParams);

        // 2.Act
        final JsonNode resources = json(api.get("/", VndMediaType.API_V1_JSON, null)).path("resources");

        // 3.Assert
        final Set<String> announced = new TreeSet<>(textValues(at(resources, path).path("queryParams")));
        announced.addAll(textValues(withItemsAt(resources, path).path("itemQueryParams")));
        assertEquals(queryParams, announced);
    }

    @Test
    void testTheIndexAnnouncesNoResourceThatNoControllerServes() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode resources = json(api.get("/", VndMediaType.API_V1_JSON, null)).path("resources");

        // 3.Assert
        assertTrue(resources.path("image").isMissingNode(), resources::toString);
    }

    @Test
    void testAWildcardAcceptGetsTheIndexToo() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get("/", "*/*", null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @Test
    void testAnotherMediaTypeIsNotAcceptable() throws Exception {
        // 1.Arrange — the index only has one representation

        // 2.Act
        final MockHttpServletResponse response = api.get("/", VndMediaType.USER_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_ACCEPTABLE, response.getStatus());
    }

    @Test
    void testTheIndexIsNotAnswerToAWrite() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response =
                api.post("/", VndMediaType.API_V1_JSON, "{}", VndMediaType.API_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_METHOD_NOT_ALLOWED, response.getStatus());
    }

    /** The templates of every path a controller serves, but the one of the index itself. */
    private static Set<String> servedPaths() {
        return controllerMethods().map(ApiIndexHttpTest::path).filter(path -> !path.equals("/"))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Stream<Method> controllerMethods() {
        return new ResourceConfig().packages("ar.edu.itba.paw.webapp.controller").getClasses().stream()
                .filter(controller -> controller.isAnnotationPresent(Path.class))
                .flatMap(controller -> Arrays.stream(controller.getDeclaredMethods()))
                .filter(method -> Stream.of(GET.class, POST.class, PUT.class, PATCH.class, DELETE.class)
                        .anyMatch(method::isAnnotationPresent));
    }

    private static String path(final Method method) {
        final Path own = method.getAnnotation(Path.class);
        return method.getDeclaringClass().getAnnotation(Path.class).value() + (own == null ? "" : own.value());
    }

    /** What {@code read} finds in the methods that serve that path with that verb. */
    private static Set<String> values(
            final String path, final Class<? extends Annotation> verb, final Function<Method, String[]> read) {
        return controllerMethods()
                .filter(method -> path(method).equals(path) && method.isAnnotationPresent(verb))
                .map(read)
                .flatMap(Arrays::stream)
                .map(value -> value.split(";")[0])
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static String[] consumes(final Method method) {
        return method.getAnnotation(Consumes.class).value();
    }

    private static String[] formParts(final Method method) {
        return Arrays.stream(method.getParameters())
                .filter(parameter -> parameter.isAnnotationPresent(FormDataParam.class))
                .map(parameter -> parameter.getAnnotation(FormDataParam.class).value())
                .toArray(String[]::new);
    }

    /** The query params of the method, and those of the form a {@code @BeanParam} binds. */
    private static String[] queryParams(final Method method) {
        final Stream<AnnotatedElement> own = Arrays.stream(method.getParameters());
        final Stream<AnnotatedElement> bound = Arrays.stream(method.getParameters())
                .filter(parameter -> parameter.isAnnotationPresent(BeanParam.class))
                .flatMap(parameter -> Arrays.stream(parameter.getType().getDeclaredFields()));
        return Stream.concat(own, bound)
                .filter(element -> element.isAnnotationPresent(QueryParam.class))
                .map(element -> element.getAnnotation(QueryParam.class).value())
                .toArray(String[]::new);
    }

    /** The resource that is at that path, or a missing node. */
    private static JsonNode at(final JsonNode resources, final String path) {
        final JsonNode byHref = find(resources, "href", path);
        return byHref.isMissingNode() ? find(resources, "hrefTemplate", path) : byHref;
    }

    /** The resource whose items are at that path, or a missing node. */
    private static JsonNode withItemsAt(final JsonNode resources, final String path) {
        return find(resources, "itemTemplate", path);
    }

    private static JsonNode find(final JsonNode resources, final String field, final String path) {
        for (final JsonNode resource : resources) {
            final String[] uri = resource.path(field).asText().split("/api", 2);
            if (uri.length == 2 && unnamed(uri[1]).equals(unnamed(path))) {
                return resource;
            }
        }
        return MissingNode.getInstance();
    }

    /** The template without the names of its variables, which each side chooses. */
    private static String unnamed(final String template) {
        return template.replaceAll("\\{[^}]+}", "{}");
    }

    private static Set<String> textValues(final JsonNode array) {
        final Set<String> values = new TreeSet<>();
        array.forEach(value -> values.add(value.asText()));
        return values;
    }

    private static JsonNode json(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsByteArray());
    }
}
