package ar.edu.itba.paw.webapp.controller;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import javax.servlet.Filter;
import javax.servlet.FilterRegistration;
import javax.servlet.ServletException;
import javax.ws.rs.HttpMethod;
import javax.ws.rs.core.MediaType;

import org.glassfish.jersey.server.ExtendedResourceContext;
import org.glassfish.jersey.server.model.Resource;
import org.glassfish.jersey.servlet.ServletContainer;
import org.mockito.Mockito;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewFilter;
import org.springframework.web.context.WebApplicationContext;

/**
 * Sends requests to the API through the filters of {@code web.xml}, in its order: the locale filter,
 * {@link OpenEntityManagerInViewFilter}, the Spring Security chain, the locale filter again, then Jersey with the
 * Spring-proxied controllers. {@code WebXmlFilterOrderTest} pins that order in {@code web.xml}.
 */
public final class ApiHttpClient {

    private static final String CONTEXT_PATH = "/paw-2026a-08";

    private final Filter openEntityManagerInViewFilter;
    private final Filter springSecurityFilterChain;
    private final Filter rydenLocaleFilter;
    private final MockServletContext servletContext;
    private final ServletContainer jersey;

    public ApiHttpClient(final WebApplicationContext applicationContext, final Filter springSecurityFilterChain,
            final Filter rydenLocaleFilter) throws ServletException {
        this.springSecurityFilterChain = springSecurityFilterChain;
        this.rydenLocaleFilter = rydenLocaleFilter;
        servletContext = new JerseyServletContext();
        servletContext.setAttribute(
                WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, applicationContext);
        openEntityManagerInViewFilter = new OpenEntityManagerInViewFilter();
        openEntityManagerInViewFilter.init(new MockFilterConfig(servletContext, "openEntityManagerInViewFilter"));
        final MockFilterConfig config = new MockFilterConfig(servletContext, "jersey");
        config.addInitParameter("jersey.config.server.provider.packages",
                "ar.edu.itba.paw.webapp.controller,ar.edu.itba.paw.webapp.exception.mapper,"
                        + "ar.edu.itba.paw.webapp.config");
        config.addInitParameter("jersey.config.server.provider.classnames",
                "org.glassfish.jersey.media.multipart.MultiPartFeature,"
                        + "org.glassfish.jersey.server.validation.ValidationFeature");
        config.addInitParameter("jersey.config.servlet.filter.contextPath", "/api");
        config.addInitParameter("jersey.config.server.wadl.disableWadl", "true");
        jersey = new ServletContainer();
        jersey.init(config);
    }

    public void close() {
        jersey.destroy();
    }

    public record ServedMethod(String verb, String template, List<String> representations) { }

    /** Read from the resource model Jersey built, after its own additions; {@code OPTIONS} is left out. */
    public List<ServedMethod> servedMethods() {
        return jersey.getApplicationHandler().getInjectionManager().getInstance(ExtendedResourceContext.class)
                .getResourceModel().getRootResources().stream()
                .flatMap(root -> servedMethods(root, ""))
                .toList();
    }

    private static Stream<ServedMethod> servedMethods(final Resource resource, final String parentTemplate) {
        final String template = parentTemplate + trimSlashes(resource.getPath());
        final Stream<ServedMethod> own = resource.getResourceMethods().stream()
                .filter(method -> !HttpMethod.OPTIONS.equals(method.getHttpMethod()))
                .map(method -> new ServedMethod(method.getHttpMethod(), template.isEmpty() ? "/" : template,
                        method.getProducedTypes().stream()
                                .map(type -> new MediaType(type.getType(), type.getSubtype()).toString())
                                .toList()));
        return Stream.concat(own,
                resource.getChildResources().stream().flatMap(child -> servedMethods(child, template)));
    }

    private static String trimSlashes(final String path) {
        final String trimmed = path == null ? "" : path.replaceAll("^/+|/+$", "");
        return trimmed.isEmpty() ? "" : "/" + trimmed;
    }

    public static String basic(final String email, final String password) {
        return "Basic " + Base64.getEncoder()
                .encodeToString((email + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    /** {@code accept} and {@code authorization} may be null: the header is then not sent. */
    public MockHttpServletResponse get(final String path, final String accept, final String authorization)
            throws Exception {
        return get(path, accept, authorization, request -> { });
    }

    /** {@code customize} adds what the other overloads do not: a cookie, an {@code Accept-Language}. */
    public MockHttpServletResponse get(
            final String path,
            final String accept,
            final String authorization,
            final Consumer<MockHttpServletRequest> customize) throws Exception {
        final MockHttpServletRequest request = request("GET", path, accept, authorization);
        customize.accept(request);
        return send(request);
    }

    public MockHttpServletResponse post(
            final String path,
            final String contentType,
            final String body,
            final String accept,
            final String authorization) throws Exception {
        return post(path, contentType, body, accept, authorization, request -> { });
    }

    public MockHttpServletResponse post(
            final String path,
            final String contentType,
            final String body,
            final String accept,
            final String authorization,
            final Consumer<MockHttpServletRequest> customize) throws Exception {
        return sendBody("POST", path, contentType, body, accept, authorization, customize);
    }

    public MockHttpServletResponse post(
            final String path,
            final String contentType,
            final byte[] body,
            final String accept,
            final String authorization) throws Exception {
        return sendBody("POST", path, contentType, body, accept, authorization, request -> { });
    }

    public MockHttpServletResponse patch(
            final String path,
            final String contentType,
            final String body,
            final String accept,
            final String authorization) throws Exception {
        return patch(path, contentType, body, accept, authorization, request -> { });
    }

    public MockHttpServletResponse patch(
            final String path,
            final String contentType,
            final String body,
            final String accept,
            final String authorization,
            final Consumer<MockHttpServletRequest> customize) throws Exception {
        return sendBody("PATCH", path, contentType, body, accept, authorization, customize);
    }

    public MockHttpServletResponse put(
            final String path,
            final String contentType,
            final String body,
            final String accept,
            final String authorization) throws Exception {
        return sendBody("PUT", path, contentType, body, accept, authorization, request -> { });
    }

    public MockHttpServletResponse put(
            final String path,
            final String contentType,
            final byte[] body,
            final String accept,
            final String authorization) throws Exception {
        return sendBody("PUT", path, contentType, body, accept, authorization, request -> { });
    }

    public MockHttpServletResponse put(
            final String path,
            final String contentType,
            final byte[] body,
            final String accept,
            final String authorization,
            final Consumer<MockHttpServletRequest> customize) throws Exception {
        return sendBody("PUT", path, contentType, body, accept, authorization, customize);
    }

    public MockHttpServletResponse delete(final String path, final String accept, final String authorization)
            throws Exception {
        return send(request("DELETE", path, accept, authorization));
    }

    /** Any verb; {@code contentType} and {@code body} may be null too: the request then carries no body. */
    public MockHttpServletResponse send(
            final String verb,
            final String path,
            final String contentType,
            final String body,
            final String accept,
            final String authorization) throws Exception {
        final MockHttpServletRequest request = request(verb, path, accept, authorization);
        if (contentType != null) {
            request.setContentType(contentType);
        }
        if (body != null) {
            request.setContent(body.getBytes(StandardCharsets.UTF_8));
        }
        return send(request);
    }

    private MockHttpServletResponse sendBody(
            final String method,
            final String path,
            final String contentType,
            final String body,
            final String accept,
            final String authorization,
            final Consumer<MockHttpServletRequest> customize) throws Exception {
        return sendBody(method, path, contentType, body.getBytes(StandardCharsets.UTF_8), accept, authorization, customize);
    }

    private MockHttpServletResponse sendBody(
            final String method,
            final String path,
            final String contentType,
            final byte[] body,
            final String accept,
            final String authorization,
            final Consumer<MockHttpServletRequest> customize) throws Exception {
        final MockHttpServletRequest request = request(method, path, accept, authorization);
        customize.accept(request);
        request.setContentType(contentType);
        request.setContent(body);
        return send(request);
    }

    private MockHttpServletRequest request(
            final String method, final String path, final String accept, final String authorization) {
        final String servletPath = "/api" + path;
        final MockHttpServletRequest request =
                new MockHttpServletRequest(servletContext, method, CONTEXT_PATH + servletPath);
        request.setContextPath(CONTEXT_PATH);
        request.setServletPath(servletPath);
        if (accept != null) {
            request.addHeader("Accept", accept);
        }
        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        return request;
    }

    private MockHttpServletResponse send(final MockHttpServletRequest request) throws Exception {
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final MockFilterChain jerseyChain = new MockFilterChain();
        rydenLocaleFilter.doFilter(request, response, (earlyRequest, earlyResponse) ->
                openEntityManagerInViewFilter.doFilter(earlyRequest, earlyResponse,
                        (viewRequest, viewResponse) -> springSecurityFilterChain.doFilter(viewRequest, viewResponse,
                                (securedRequest, securedResponse) -> rydenLocaleFilter.doFilter(
                                        securedRequest, securedResponse, (localizedRequest, localizedResponse) ->
                                                jersey.doFilter(localizedRequest, localizedResponse, jerseyChain)))));
        return response;
    }

    /** Jersey reads its own filter mapping from the context, which the Spring mock does not keep. */
    private static final class JerseyServletContext extends MockServletContext {

        @Override
        public FilterRegistration getFilterRegistration(final String filterName) {
            final FilterRegistration registration = Mockito.mock(FilterRegistration.class);
            Mockito.when(registration.getUrlPatternMappings()).thenReturn(List.of("/api/*"));
            return registration;
        }
    }
}
