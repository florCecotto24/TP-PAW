package ar.edu.itba.paw.webapp.config;

import java.util.List;
import java.util.stream.Stream;

import org.glassfish.jersey.server.ResourceConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.security.ContentSecurityPolicy;
import ar.edu.itba.paw.webapp.security.SecurityErrorWriter;
import ar.edu.itba.paw.webapp.security.UnservedApiRequestMatcher;
import ar.edu.itba.paw.webapp.security.auth.PendingCatalogRequestMatcher;
import ar.edu.itba.paw.webapp.security.auth.RydenAuthenticationProvider;
import ar.edu.itba.paw.webapp.security.jwt.BearerChallenge;
import ar.edu.itba.paw.webapp.security.jwt.JwtAuthenticationFilter;
import ar.edu.itba.paw.webapp.security.jwt.TokenService;

/**
 * Stateless Spring Security for the REST API: no sessions, no form login,
 * no remember-me, no CSRF. Authentication is resolved per-request from the {@code Authorization} header by
 * {@link JwtAuthenticationFilter}. Every request needs a session except outside {@code /api} (the SPA build), an exact
 * list of public routes, and what no controller serves ({@link UnservedApiRequestMatcher}), which Jersey answers 404
 * or 405.
 *
 * Fine-grained owner/admin/participant scoping is delegated to Spring Security's method-security AOP
 * interceptor via {@code @PreAuthorize} on the JAX-RS resource methods (backed by the predicate beans in
 * {@code webapp.support}, e.g. {@code UserResourceAccess}/{@code ReservationResourceAccess}/
 * {@code CarResourceAccess}).
 * {@code proxyTargetClass = true} is required because JAX-RS resources are concrete classes with no
 * interface (Jersey's {@code SpringComponentProvider} only recognizes {@code @Component} beans and resolves
 * them through the Spring proxy, so the advised bean must be CGLIB-proxyable — the resource classes touched
 * by {@code @PreAuthorize} are therefore non-final). A handful of checks stay imperative in the resource
 * body where the decision genuinely depends on parsed request content (e.g. per-field PATCH routing) rather
 * than being a pure precondition on the path/query parameters.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity(proxyTargetClass = true)
public class WebAuthConfig {

    /** The package {@code web.xml} gives Jersey to scan for resources. */
    private static final String CONTROLLERS_PACKAGE = "ar.edu.itba.paw.webapp.controller";

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(
            final RydenAuthenticationProvider rydenAuthenticationProvider) {
        return new ProviderManager(List.of(rydenAuthenticationProvider));
    }

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new RequestAttributeSecurityContextRepository();
    }

    /** Stateless: no SavedRequest / post-login redirects. */
    @Bean
    public RequestCache requestCache() {
        return new NullRequestCache();
    }

    /**
     * Static SPA assets bypass the security filter chain entirely (no SecurityContext work, no headers
     * processing).
     */
    @Bean
    public WebSecurityCustomizer staticResourcesSecurityCustomizer() {
        return web -> web.ignoring().requestMatchers("/public/**");
    }

    /**
     * What the firewall of the chain rejects (a {@code //} or a {@code ;} in the path, an unknown verb) is a mistake
     * of the client. Without this bean the exception reaches the container, which answers 500. The answer is 400 for a
     * verb too: a 405 has to say which ones the resource takes, and nothing here knows them.
     */
    @Bean
    public RequestRejectedHandler requestRejectedHandler(final SecurityErrorWriter securityErrorWriter) {
        return (request, response, rejection) -> securityErrorWriter.badRequest(
                response, MessageKeys.ERROR_REQUEST_REJECTED, MessageKeys.ERROR_REQUEST_REJECTED);
    }

    @Bean
    public JwtAuthenticationFilter jwtAuthenticationFilter(
            final AuthenticationManager authenticationManager,
            final TokenService tokenService,
            final UserService userService,
            final SecurityErrorWriter securityErrorWriter) {
        return new JwtAuthenticationFilter(authenticationManager, tokenService, userService, securityErrorWriter);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            final HttpSecurity http,
            final AuthenticationManager authenticationManager,
            final JwtAuthenticationFilter jwtFilter,
            final SecurityContextRepository securityContextRepository,
            final SecurityErrorWriter securityErrorWriter) throws Exception {

        http
                // No cookie authenticates a request: the SPA sets the Authorization header itself, so another site
                // cannot make the browser send it.
                .csrf(csrf -> csrf.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable())
                .anonymous(anon -> {
                })
                .authenticationManager(authenticationManager)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(ctx -> ctx.securityContextRepository(securityContextRepository))
                .headers(headers -> headers
                        // X-Content-Type-Options: nosniff — never let the browser MIME-sniff a response
                        // body into an executable type (defence in depth alongside per-binary headers).
                        .contentTypeOptions(contentTypeOptions -> {
                        })
                        // X-Frame-Options: DENY — the SPA never frames itself (clickjacking protection),
                        // aligned with the CSP frame-ancestors 'none'.
                        .frameOptions(frameOptions -> frameOptions.deny())
                        // Referrer-Policy: strip path/query when navigating cross-origin so internal
                        // resource URLs (which may carry ids) never leak in the Referer header.
                        .referrerPolicy(referrer -> referrer.policy(
                                ReferrerPolicyHeaderWriter
                                        .ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .contentSecurityPolicy(csp -> csp.policyDirectives(ContentSecurityPolicy.DIRECTIVES)))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(new NegatedRequestMatcher(ant("/api/**"))).permitAll()
                        // CORS preflight (harmless when same-origin).
                        .requestMatchers(ant(HttpMethod.OPTIONS, "/api/**")).permitAll()
                        .requestMatchers(ant(HttpMethod.HEAD, "/api"), ant(HttpMethod.HEAD, "/api/")).permitAll()
                        // Pending brands and models (?validated=false, ?pendingModels=true) are the admin
                        // moderation queue.
                        .requestMatchers(new PendingCatalogRequestMatcher()).hasRole(UserRole.ADMIN.name())
                        // Public reads: catalog + public car/profile data (Jersey under /api/*).
                        .requestMatchers(publicReads(
                                "/api", "/api/config",
                                "/api/brands", "/api/brands/*",
                                "/api/brands/*/models", "/api/brands/*/models/*",
                                "/api/brands/*/models/*/price-insight",
                                "/api/cars", "/api/cars/*",
                                "/api/cars/*/availabilities", "/api/cars/*/availabilities/*",
                                "/api/cars/*/bookable-segments",
                                "/api/cars/*/pictures", "/api/cars/*/pictures/*",
                                "/api/neighborhoods", "/api/neighborhoods/*",
                                "/api/reviews", "/api/reviews/*", "/api/reviews/*/image",
                                "/api/users/*", "/api/users/*/profile-picture")).permitAll()
                        // POST /users: registration and the two code requests (password reset, new
                        // verification code). Only an admin may send the admin role: @PreAuthorize on
                        // UserController.createUser.
                        .requestMatchers(ant(HttpMethod.POST, "/api/users")).permitAll()
                        .requestMatchers(new UnservedApiRequestMatcher(
                                new ResourceConfig().packages(CONTROLLERS_PACKAGE).getClasses())).permitAll()
                        // Everything else needs authentication; owner/admin/participant scoping is per-resource.
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(restAuthenticationEntryPoint(securityErrorWriter))
                        .accessDeniedHandler(restAccessDeniedHandler(securityErrorWriter)))
                // Runs before anonymous + authorization so a valid token populates the context first.
                .addFilterBefore(jwtFilter, AnonymousAuthenticationFilter.class)
                .cors(cors -> cors.disable());

        return http.build();
    }

    private static AntPathRequestMatcher ant(final String pattern) {
        return new AntPathRequestMatcher(pattern);
    }

    private static AntPathRequestMatcher ant(final HttpMethod method, final String pattern) {
        return new AntPathRequestMatcher(pattern, method.name());
    }

    /**
     * GET and HEAD of each path: Jersey answers a HEAD with the headers of the GET, so both are public or
     * neither is. Jersey also serves a path with a trailing slash, which an ant pattern tells apart.
     */
    private static RequestMatcher[] publicReads(final String... paths) {
        return Stream.of(paths)
                .flatMap(path -> Stream.of(path, path + "/"))
                .flatMap(path -> Stream.of(ant(HttpMethod.GET, path), ant(HttpMethod.HEAD, path)))
                .toArray(RequestMatcher[]::new);
    }

    /** 401 (no authentication) as a vnd.paw.error body — never a redirect to a login page. */
    private static AuthenticationEntryPoint restAuthenticationEntryPoint(final SecurityErrorWriter errorWriter) {
        // Only advertise Bearer: Basic is accepted on login-style requests (`Authorization: Basic` built by
        // the SPA's own JS, never a browser-native prompt) but is never the scheme actually protecting a
        // resource here — advertising "Basic" makes any browser that reaches a 401 directly (typed URL,
        // broken subresource link, no-JS request) pop up its native credential dialog.
        return (request, response, authException) -> errorWriter.unauthorized(
                response, BearerChallenge.DEFAULT, MessageKeys.ERROR_UNAUTHORIZED, MessageKeys.ERROR_UNAUTHORIZED);
    }

    /** 403 (authenticated but not allowed). */
    private static AccessDeniedHandler restAccessDeniedHandler(final SecurityErrorWriter errorWriter) {
        return (request, response, accessDeniedException) ->
                errorWriter.forbidden(response, MessageKeys.ERROR_FORBIDDEN, MessageKeys.ERROR_FORBIDDEN);
    }
}
