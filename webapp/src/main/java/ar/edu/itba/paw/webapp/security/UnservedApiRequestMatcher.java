package ar.edu.itba.paw.webapp.security;

import java.util.List;
import java.util.Objects;
import java.util.Set;

import javax.servlet.http.HttpServletRequest;

import org.glassfish.jersey.server.model.Resource;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.util.matcher.RequestMatcher;

/** Matches the API requests that no controller method serves: Jersey answers them 404 or 405. */
public final class UnservedApiRequestMatcher implements RequestMatcher {

    private static final String API_PATH = "/api";

    private final List<Resource> resources;

    public UnservedApiRequestMatcher(final Set<Class<?>> controllers) {
        resources = controllers.stream().map(Resource::from).filter(Objects::nonNull).toList();
        if (resources.isEmpty()) {
            throw new IllegalStateException("No controllers found: every API route would be open.");
        }
    }

    @Override
    public boolean matches(final HttpServletRequest request) {
        final String path = request.getRequestURI().substring(request.getContextPath().length());
        if (!path.equals(API_PATH) && !path.startsWith(API_PATH + "/")) {
            return false;
        }
        // Jersey drops matrix parameters before routing; escapes are not decoded here. Both stay closed.
        if (path.indexOf(';') >= 0 || path.indexOf('%') >= 0) {
            return false;
        }
        final String resourcePath = path.substring(API_PATH.length());
        return resources.stream().noneMatch(root -> serves(root, request.getMethod(), resourcePath));
    }

    private static boolean serves(final Resource resource, final String verb, final String path) {
        final java.util.regex.MatchResult match = resource.getPathPattern().match(path);
        if (match == null) {
            return false;
        }
        final String rest = Objects.requireNonNullElse(match.group(match.groupCount()), "");
        final boolean endsHere = rest.isEmpty() || "/".equals(rest);
        return resource.getResourceLocator() != null
                || endsHere && answers(resource, verb)
                || resource.getChildResources().stream().anyMatch(child -> serves(child, verb, rest));
    }

    private static boolean answers(final Resource resource, final String verb) {
        final String asked = HttpMethod.HEAD.matches(verb) ? HttpMethod.GET.name() : verb;
        return resource.getResourceMethods().stream().anyMatch(method -> asked.equals(method.getHttpMethod()));
    }
}
