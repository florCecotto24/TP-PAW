package ar.edu.itba.paw.webapp.security.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.services.user.EmailVerificationService;
import ar.edu.itba.paw.services.user.PasswordLoginService;
import ar.edu.itba.paw.services.user.PasswordResetService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.security.auth.exception.LoginRateLimitedAuthenticationException;
import ar.edu.itba.paw.webapp.security.auth.exception.OtpRateLimitedAuthenticationException;
import ar.edu.itba.paw.webapp.security.auth.exception.PasswordResetRequiredAuthenticationException;

@ExtendWith(MockitoExtension.class)
class RydenAuthenticationProviderTest {

    private static final long USER_ID = 42L;
    private static final String EMAIL = "ana@example.com";
    private static final String SECRET = "482913";
    private static final String HASH = "stored-hash";

    @Mock
    private UserService userService;
    @Mock
    private EmailVerificationService emailVerificationService;
    @Mock
    private PasswordLoginService passwordLoginService;
    @Mock
    private PasswordResetService passwordResetService;

    private RydenAuthenticationProvider provider;

    @BeforeEach
    void setUp() {
        provider = new RydenAuthenticationProvider(userService, emailVerificationService, passwordLoginService,
                passwordResetService, new BCryptPasswordEncoder());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void testAVerifiedAccountWithoutAPasswordIsSentToTheReset(final String hash) {
        // 1.Arrange
        storedAccount(hash, true);

        // 2.Act / 3.Assert
        assertThrows(PasswordResetRequiredAuthenticationException.class, this::signIn);
    }

    @Test
    void testAnAccountWithoutAPasswordGetsInWithAValidResetCode() {
        // 1.Arrange
        storedAccount(null, true);
        Mockito.when(passwordResetService.matchesResetCode(EMAIL, SECRET)).thenReturn(true);

        // 2.Act
        final Authentication authentication = signIn();

        // 3.Assert
        assertInstanceOf(AccountCodeAuthenticationToken.class, authentication);
        assertEquals(Set.of(RydenAuthorities.PASSWORD_RESET_OTP), authorities(authentication));
    }

    @Test
    void testTheRightPasswordGrantsTheRolesOfTheAccount() {
        // 1.Arrange
        final User user = storedAccount(HASH, true);
        Mockito.when(passwordLoginService.matchesPassword(user, SECRET)).thenReturn(true);
        Mockito.when(userService.findRolesForUser(USER_ID)).thenReturn(List.of(UserRole.USER));

        // 2.Act
        final Authentication authentication = signIn();

        // 3.Assert
        assertEquals(Set.of("ROLE_USER"), authorities(authentication));
    }

    @Test
    void testAValidResetCodeGrantsOnlyThePasswordReset() {
        // 1.Arrange
        storedAccount(HASH, true);
        Mockito.when(passwordResetService.matchesResetCode(EMAIL, SECRET)).thenReturn(true);

        // 2.Act
        final Authentication authentication = signIn();

        // 3.Assert
        assertInstanceOf(AccountCodeAuthenticationToken.class, authentication);
        assertEquals(Set.of(RydenAuthorities.PASSWORD_RESET_OTP), authorities(authentication));
    }

    @Test
    void testAWrongPasswordIsBadCredentials() {
        // 1.Arrange
        storedAccount(HASH, true);

        // 2.Act / 3.Assert
        assertThrows(BadCredentialsException.class, this::signIn);
    }

    @Test
    void testPastTheLoginLimitTheSignInSaysHowLongToWait() {
        // 1.Arrange
        final User user = storedAccount(HASH, true);
        Mockito.when(passwordLoginService.matchesPassword(user, SECRET)).thenThrow(exceeded());

        // 2.Act
        final LoginRateLimitedAuthenticationException ex =
                assertThrows(LoginRateLimitedAuthenticationException.class, this::signIn);

        // 3.Assert
        assertEquals(600, ex.getRetryAfterSeconds());
    }

    @Test
    void testPastTheLoginLimitAValidResetCodeStillGetsIn() {
        // 1.Arrange
        final User user = storedAccount(HASH, true);
        Mockito.when(passwordLoginService.matchesPassword(user, SECRET)).thenThrow(exceeded());
        Mockito.when(passwordResetService.matchesResetCode(EMAIL, SECRET)).thenReturn(true);

        // 2.Act
        final Authentication authentication = signIn();

        // 3.Assert
        assertInstanceOf(AccountCodeAuthenticationToken.class, authentication);
    }

    @Test
    void testPastTheCodeLimitTheSignInIsAnOtpLockout() {
        // 1.Arrange
        storedAccount(HASH, true);
        Mockito.when(passwordResetService.matchesResetCode(EMAIL, SECRET)).thenThrow(exceeded());

        // 2.Act / 3.Assert
        assertThrows(OtpRateLimitedAuthenticationException.class, this::signIn);
    }

    @Test
    void testAValidVerificationCodeGrantsOnlyTheEmailVerification() {
        // 1.Arrange
        storedAccount(null, false);
        Mockito.when(emailVerificationService.matchesVerificationCode(EMAIL, SECRET)).thenReturn(true);

        // 2.Act
        final Authentication authentication = signIn();

        // 3.Assert
        assertEquals(Set.of(RydenAuthorities.EMAIL_VERIFICATION_OTP), authorities(authentication));
    }

    @Test
    void testAValidVerificationCodeKeepsTheCodeForThePatch() {
        // 1.Arrange
        storedAccount(null, false);
        Mockito.when(emailVerificationService.matchesVerificationCode(EMAIL, SECRET)).thenReturn(true);

        // 2.Act
        final Authentication authentication = signIn();

        // 3.Assert
        assertEquals(SECRET, assertInstanceOf(AccountCodeAuthenticationToken.class, authentication).getCode());
    }

    @Test
    void testAnUnverifiedAccountWithAWrongCodeIsBadCredentials() {
        // 1.Arrange
        storedAccount(HASH, false);
        Mockito.when(emailVerificationService.matchesVerificationCode(EMAIL, SECRET)).thenReturn(false);

        // 2.Act / 3.Assert
        assertThrows(BadCredentialsException.class, this::signIn);
    }

    @Test
    void testPastTheCodeLimitAVerificationCodeIsAnOtpLockout() {
        // 1.Arrange
        storedAccount(HASH, false);
        Mockito.when(emailVerificationService.matchesVerificationCode(EMAIL, SECRET)).thenThrow(exceeded());

        // 2.Act / 3.Assert
        assertThrows(OtpRateLimitedAuthenticationException.class, this::signIn);
    }

    @Test
    void testAnUnknownEmailIsBadCredentials() {
        // 1.Arrange
        Mockito.when(userService.findByEmailForAuthentication(EMAIL)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        assertThrows(BadCredentialsException.class, this::signIn);
    }

    private Authentication signIn() {
        return provider.authenticate(new UsernamePasswordAuthenticationToken(EMAIL, SECRET));
    }

    private User storedAccount(final String hash, final boolean verified) {
        final User user = User.builder()
                .id(USER_ID)
                .email(EMAIL)
                .forename("Ana")
                .surname("Beltran")
                .passwordHash(hash)
                .emailValidated(verified)
                .userRole(UserRole.USER)
                .memberSince(LocalDate.of(2024, 1, 1))
                .build();
        Mockito.when(userService.findByEmailForAuthentication(EMAIL)).thenReturn(Optional.of(user));
        return user;
    }

    private static OtpAttemptsExceededException exceeded() {
        return new OtpAttemptsExceededException(Duration.ofMinutes(10));
    }

    private static Set<String> authorities(final Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }
}
