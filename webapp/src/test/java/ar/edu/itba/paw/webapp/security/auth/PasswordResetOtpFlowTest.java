package ar.edu.itba.paw.webapp.security.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import javax.servlet.FilterChain;
import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorFactory;
import javax.validation.ConstraintViolationException;
import javax.validation.Validation;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.validation.Validator;
import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import java.util.concurrent.atomic.AtomicReference;
import org.mockito.Mockito;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.PasswordResetCodeInvalidException;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.review.ReviewService;
import ar.edu.itba.paw.services.user.EmailVerificationService;
import ar.edu.itba.paw.services.user.PasswordResetService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.config.WebAuthConfig;
import ar.edu.itba.paw.webapp.config.properties.AppSecurityJwtProperties;
import ar.edu.itba.paw.webapp.form.user.UserPatchForm;
import ar.edu.itba.paw.webapp.security.jwt.JwtAuthenticationFilter;
import ar.edu.itba.paw.webapp.security.jwt.JwtTokenService;
import ar.edu.itba.paw.policy.UserValidationPolicy;
import ar.edu.itba.paw.webapp.support.CurrentUserResolver;
import ar.edu.itba.paw.webapp.support.FormValidationSupport;
import ar.edu.itba.paw.webapp.validation.user.RegistrationPasswordRulesValidator;
import ar.edu.itba.paw.webapp.support.UserPatchSupport;
import ar.edu.itba.paw.webapp.support.UserRepresentationSupport;
import ar.edu.itba.paw.webapp.config.JacksonConfig;
import ar.edu.itba.paw.webapp.security.SecurityErrorWriter;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/**
 * The password reset end to end through the real authentication stack: {@link JwtAuthenticationFilter},
 * the {@code ProviderManager} of {@link WebAuthConfig} (which erases credentials after authenticating) and {@link RydenAuthenticationProvider}, then {@code PATCH /users/{id}} as
 * {@code UserController} routes it. Only persistence is replaced, by an in-memory reset service and user.
 */
class PasswordResetOtpFlowTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String SECRET = "unit-test-secret-value-please-change-me-long-enough";
    private static final long USER_ID = 42L;
    private static final String EMAIL = "ana@example.com";
    private static final String OLD_PASSWORD = "oldPass12";
    private static final String NEW_PASSWORD = "newPass34";
    private static final String RESET_CODE = "482913";

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    private User user;
    private UserService userService;
    private InMemoryPasswordResetService passwordResetService;
    private JwtAuthenticationFilter filter;
    private UserPatchSupport userPatchSupport;

    @BeforeEach
    void setUp() throws Exception {
        user = User.builder()
                .id(USER_ID)
                .email(EMAIL)
                .forename("Ana")
                .surname("Beltran")
                .passwordHash(passwordEncoder.encode(OLD_PASSWORD))
                .emailValidated(true)
                .userRole(UserRole.USER)
                .memberSince(LocalDate.of(2024, 1, 1))
                .build();
        userService = Mockito.mock(UserService.class);
        Mockito.when(userService.findByEmailForAuthentication(EMAIL)).thenReturn(Optional.of(user));
        passwordResetService = new InMemoryPasswordResetService(user, passwordEncoder);

        final RydenAuthenticationProvider provider = new RydenAuthenticationProvider(
                userService, Mockito.mock(EmailVerificationService.class),
                (account, rawPassword) -> passwordEncoder.matches(rawPassword, account.getPasswordHash().orElseThrow()),
                passwordResetService, passwordEncoder);
        final MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        final JwtTokenService tokenService =
                new JwtTokenService(new AppSecurityJwtProperties(SECRET, "ryden", 15, 30), environment, Clock.systemUTC());
        filter = new JwtAuthenticationFilter(
                new WebAuthConfig().authenticationManager(provider), tokenService, userService,
                new SecurityErrorWriter(new JacksonConfig().objectMapper(), new LocaleMessages(new StaticMessageSource())));
        userPatchSupport = new UserPatchSupport(
                userService, passwordResetService, null, tokenService, formValidationSupport(),
                new UserRepresentationSupport(
                        userService, Mockito.mock(ReviewService.class), Mockito.mock(ReservationService.class)));

        // POST /users with the password-reset type, no session.
        passwordResetService.requestPasswordReset(EMAIL, Locale.ENGLISH);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testPasswordPatchWithTheResetCodeSetsTheNewPassword() throws Exception {
        // 1.Arrange
        Mockito.when(userService.getUserById(USER_ID)).thenReturn(Optional.of(user));
        final MockHttpServletRequest request = resetPatchRequest(RESET_CODE);

        // 2.Act
        filter.doFilter(request, new MockHttpServletResponse(), new UserPatchChain(newPasswordPatch()));

        // 3.Assert
        assertTrue(passwordEncoder.matches(NEW_PASSWORD, user.getPasswordHash().orElseThrow()));
    }

    @Test
    void testTheNewPasswordSignsInAfterTheReset() throws Exception {
        // 1.Arrange
        Mockito.when(userService.getUserById(USER_ID)).thenReturn(Optional.of(user));
        Mockito.when(userService.findRolesForUser(USER_ID)).thenReturn(List.of(UserRole.USER));
        filter.doFilter(resetPatchRequest(RESET_CODE), new MockHttpServletResponse(),
                new UserPatchChain(newPasswordPatch()));
        final MockHttpServletResponse loginResponse = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(basicRequest("GET", "/paw-2026a-08/api", NEW_PASSWORD), loginResponse,
                new UserPatchChain(null));

        // 3.Assert
        assertNotNull(loginResponse.getHeader("X-Access-Token"));
    }

    @Test
    void testAUsedResetCodeNoLongerAuthenticates() throws Exception {
        // 1.Arrange
        Mockito.when(userService.getUserById(USER_ID)).thenReturn(Optional.of(user));
        filter.doFilter(resetPatchRequest(RESET_CODE), new MockHttpServletResponse(),
                new UserPatchChain(newPasswordPatch()));
        final MockHttpServletResponse secondResponse = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(resetPatchRequest(RESET_CODE), secondResponse, new UserPatchChain(newPasswordPatch()));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, secondResponse.getStatus());
    }

    @Test
    void testTheResetCodeAuthenticatesThePatchOfItsUser() throws Exception {
        // 1.Arrange
        final AtomicReference<Authentication> seen = new AtomicReference<>();

        // 2.Act
        filter.doFilter(resetPatchRequest(RESET_CODE), new MockHttpServletResponse(),
                (req, res) -> seen.set(SecurityContextHolder.getContext().getAuthentication()));

        // 3.Assert
        assertNotNull(seen.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATCH /paw-2026a-08/api/users/" + USER_ID + "/favorites/9", "GET /paw-2026a-08/api/users/"
            + USER_ID, "PATCH /paw-2026a-08/api/cars/3"})
    void testTheResetCodeAuthenticatesNothingButThatPatch(final String route) throws Exception {
        // 1.Arrange
        final String[] parts = route.split(" ");
        final AtomicReference<Authentication> seen = new AtomicReference<>();

        // 2.Act
        filter.doFilter(basicRequest(parts[0], parts[1], RESET_CODE), new MockHttpServletResponse(),
                (req, res) -> seen.set(SecurityContextHolder.getContext().getAuthentication()));

        // 3.Assert
        assertNull(seen.get());
    }

    /** What Jersey does past the filter for {@code PATCH /users/{id}}: {@code UserController.patchUser}. */
    @Test
    void testABlankNewPasswordIsRejectedAndKeepsTheOldOne() throws Exception {
        // 1.Arrange
        Mockito.when(userService.getUserById(USER_ID)).thenReturn(Optional.of(user));
        final MockHttpServletRequest request = resetPatchRequest(RESET_CODE);
        final UserPatchForm blank = patch("{\"password\": \"        \", \"passwordConfirm\": \"        \"}");

        // 2.Act
        final ConstraintViolationException ex = assertThrows(ConstraintViolationException.class,
                () -> filter.doFilter(request, new MockHttpServletResponse(), new UserPatchChain(blank)));

        // 3.Assert
        assertTrue(ex.getConstraintViolations().stream()
                .anyMatch(v -> "password".equals(v.getPropertyPath().toString())));
        assertTrue(passwordEncoder.matches(OLD_PASSWORD, user.getPasswordHash().orElseThrow()));
    }

    @Test
    void testANewPasswordOver72BytesIsRejected() throws Exception {
        // 1.Arrange — 40 characters, 80 bytes
        Mockito.when(userService.getUserById(USER_ID)).thenReturn(Optional.of(user));
        final MockHttpServletRequest request = resetPatchRequest(RESET_CODE);
        final String accented = "\u00e1".repeat(40);
        final UserPatchForm tooLong =
                patch("{\"password\": \"" + accented + "\", \"passwordConfirm\": \"" + accented + "\"}");

        // 2.Act
        final ConstraintViolationException ex = assertThrows(ConstraintViolationException.class,
                () -> filter.doFilter(request, new MockHttpServletResponse(), new UserPatchChain(tooLong)));

        // 3.Assert
        assertTrue(ex.getConstraintViolations().stream()
                .anyMatch(v -> "password".equals(v.getPropertyPath().toString())));
    }

    private static FormValidationSupport formValidationSupport() {
        final UserValidationPolicy policy =
                UserValidationPolicy.fromValidatedConfiguration(8, 72, 200, 50, 30, 500, "^[0-9+]+$");
        final StaticMessageSource messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        final Validator validator = Validation.byDefaultProvider().configure()
                .constraintValidatorFactory(new ConstraintValidatorFactory() {
                    @Override
                    @SuppressWarnings("unchecked") // the key names the class, so T is that validator
                    public <T extends ConstraintValidator<?, ?>> T getInstance(final Class<T> key) {
                        try {
                            return key == RegistrationPasswordRulesValidator.class
                                    ? (T) new RegistrationPasswordRulesValidator(policy, messages)
                                    : key.getDeclaredConstructor().newInstance();
                        } catch (ReflectiveOperationException e) {
                            throw new IllegalStateException(e);
                        }
                    }

                    @Override
                    public void releaseInstance(final ConstraintValidator<?, ?> instance) {
                    }
                })
                .buildValidatorFactory().getValidator();
        return new FormValidationSupport(validator, List.of(), new StaticMessageSource());
    }

    private final class UserPatchChain implements FilterChain {

        private final UserPatchForm patch;

        UserPatchChain(final UserPatchForm patch) {
            this.patch = patch;
        }

        @Override
        public void doFilter(final ServletRequest request, final ServletResponse response) {
            if (patch != null) {
                userPatchSupport.apply(USER_ID, patch, new CurrentUserResolver().currentPrincipalOrNull(),
                        uriInfo(), (HttpServletRequest) request, (HttpServletResponse) response);
            }
        }
    }

    /**
     * One user's reset codes, in memory. Mirrors the rules of {@code PasswordResetServiceImpl} the flow
     * depends on: the old password keeps working until a matching code is consumed with the new one.
     */
    private static final class InMemoryPasswordResetService implements PasswordResetService {

        private final User user;
        private final PasswordEncoder passwordEncoder;
        private String activeCode;

        InMemoryPasswordResetService(final User user, final PasswordEncoder passwordEncoder) {
            this.user = user;
            this.passwordEncoder = passwordEncoder;
        }

        @Override
        public boolean initiatePasswordReset(final String email, final Locale locale) {
            throw new UnsupportedOperationException("Not part of the reset flow.");
        }

        @Override
        public void requestPasswordReset(final String email, final Locale locale) {
            activeCode = RESET_CODE;
        }

        @Override
        public void completePasswordReset(final String email, final String code, final String newPassword,
                                          final String newPasswordConfirm) {
            if (!matchesResetCode(email, code)) {
                throw new PasswordResetCodeInvalidException(MessageKeys.USER_PASSWORD_RESET_CODE_INVALID);
            }
            activeCode = null;
            user.setPasswordHash(passwordEncoder.encode(newPassword));
            user.bumpPasswordVersion();
        }

        @Override
        public boolean matchesResetCode(final String email, final String code) {
            return user.getEmail().equals(email) && activeCode != null && activeCode.equals(code);
        }

        @Override
        public void discardCodesOf(final long userId) {
            activeCode = null;
        }

        @Override
        public int purgeExpiredCodes(final Instant now) {
            return 0;
        }
    }

    private static UriInfo uriInfo() {
        final UriInfo uriInfo = Mockito.mock(UriInfo.class);
        Mockito.when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/paw-2026a-08/api/"));
        return uriInfo;
    }

    private static UserPatchForm newPasswordPatch() throws Exception {
        return patch("{\"password\": \"" + NEW_PASSWORD + "\", \"passwordConfirm\": \"" + NEW_PASSWORD + "\"}");
    }

    private static UserPatchForm patch(final String json) throws Exception {
        return MAPPER.readValue(json, UserPatchForm.class);
    }

    private static MockHttpServletRequest resetPatchRequest(final String code) {
        return basicRequest("PATCH", "/paw-2026a-08/api/users/" + USER_ID, code);
    }

    private static MockHttpServletRequest basicRequest(final String method, final String uri, final String secret) {
        final MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setContextPath("/paw-2026a-08");
        final String basic = Base64.getEncoder()
                .encodeToString((EMAIL + ":" + secret).getBytes(StandardCharsets.UTF_8));
        request.addHeader("Authorization", "Basic " + basic);
        return request;
    }
}
