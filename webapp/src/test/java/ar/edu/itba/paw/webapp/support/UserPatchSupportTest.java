package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Locale;

import javax.ws.rs.NotAuthorizedException;
import javax.ws.rs.core.Response;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.models.dto.profile.UserPatchCommand;
import ar.edu.itba.paw.services.user.EmailVerificationService;
import ar.edu.itba.paw.services.user.PasswordResetService;
import ar.edu.itba.paw.webapp.form.user.UserPatchForm;
import ar.edu.itba.paw.webapp.security.auth.RydenAuthorities;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

class UserPatchSupportTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private UserPatchSupport support;

    @BeforeEach
    void setUp() {
        support = new UserPatchSupport(null, null, null, null, null, null);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testPasswordResetOtpAllowsPasswordAndConfirmationOnly() {
        // 1.Arrange
        setPasswordResetOtpAuthentication();
        final UserPatchForm form = new UserPatchForm();
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        final UserPatchCommand command = support.toPatchCommand(form);

        // 2.Act / 3.Assert
        assertDoesNotThrow(() -> support.assertPasswordResetOtpPatchAllowed(form, command));
    }

    @Test
    void testPasswordResetOtpRejectsProfileFields() {
        // 1.Arrange
        setPasswordResetOtpAuthentication();
        final UserPatchForm form = new UserPatchForm();
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        form.setForename("Ada");
        final UserPatchCommand command = support.toPatchCommand(form);

        // 2.Act / 3.Assert
        assertThrows(AccessDeniedException.class, () -> support.assertPasswordResetOtpPatchAllowed(form, command));
    }

    @Test
    void testPasswordResetOtpRejectsAdminFields() {
        // 1.Arrange
        setPasswordResetOtpAuthentication();
        final UserPatchForm form = new UserPatchForm();
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        form.setBlocked(Boolean.TRUE);
        final UserPatchCommand command = support.toPatchCommand(form);

        // 2.Act / 3.Assert
        assertThrows(AccessDeniedException.class, () -> support.assertPasswordResetOtpPatchAllowed(form, command));
    }

    @Test
    void testPasswordResetOtpRejectsCurrentPasswordField() {
        // 1.Arrange
        setPasswordResetOtpAuthentication();
        final UserPatchForm form = new UserPatchForm();
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        form.setCurrentPassword("oldPass12");
        final UserPatchCommand command = support.toPatchCommand(form);

        // 2.Act / 3.Assert
        assertThrows(AccessDeniedException.class, () -> support.assertPasswordResetOtpPatchAllowed(form, command));
    }

    @Test
    void testPasswordResetRequestAnswersNoContentWithoutSession() throws Exception {
        // 1.Arrange — the stubbed services do nothing: only the HTTP answer is under test here.
        final UserPatchSupport withServices = supportWithCodeServices();
        final UserPatchForm form = MAPPER.readValue("{\"password\": null}", UserPatchForm.class);

        // 2.Act
        final Response response = withServices.apply(7L, form, null, Locale.ENGLISH, null, null);

        // 3.Assert
        assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testVerificationCodeRequestAnswersNoContentWithoutSession() throws Exception {
        // 1.Arrange
        final UserPatchSupport withServices = supportWithCodeServices();
        final UserPatchForm form = MAPPER.readValue("{\"emailVerified\": false}", UserPatchForm.class);

        // 2.Act
        final Response response = withServices.apply(7L, form, null, Locale.ENGLISH, null, null);

        // 3.Assert
        assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testAnyOtherBodyWithoutSessionIsUnauthorized() throws Exception {
        // 1.Arrange
        final UserPatchSupport withServices = supportWithCodeServices();
        final UserPatchForm form = MAPPER.readValue("{\"forename\": \"Ada\"}", UserPatchForm.class);

        // 2.Act / 3.Assert
        assertThrows(NotAuthorizedException.class,
                () -> withServices.apply(7L, form, null, Locale.ENGLISH, null, null));
    }

    @Test
    void testNewPasswordWithoutSessionIsUnauthorized() throws Exception {
        // 1.Arrange — without a reset code in Basic, setting a password needs a session.
        final UserPatchSupport withServices = supportWithCodeServices();
        final UserPatchForm form = MAPPER.readValue(
                "{\"password\": \"newPass12\", \"passwordConfirm\": \"newPass12\"}", UserPatchForm.class);

        // 2.Act / 3.Assert
        assertThrows(NotAuthorizedException.class,
                () -> withServices.apply(7L, form, null, Locale.ENGLISH, null, null));
    }

    @Test
    void testNormalAuthenticationKeepsProfilePatchAllowedForServiceAuthorization() {
        // 1.Arrange
        final UserPatchForm form = new UserPatchForm();
        form.setForename("Ada");
        final UserPatchCommand command = support.toPatchCommand(form);

        // 2.Act / 3.Assert
        assertDoesNotThrow(() -> support.assertPasswordResetOtpPatchAllowed(form, command));
    }

    private static UserPatchSupport supportWithCodeServices() {
        return new UserPatchSupport(
                null,
                Mockito.mock(PasswordResetService.class),
                Mockito.mock(EmailVerificationService.class),
                null,
                null,
                null);
    }

    private static void setPasswordResetOtpAuthentication() {
        final RydenUserDetails principal = RydenUserDetails.builder()
                .userId(7L)
                .email("user@example.com")
                .forename("Ada")
                .surname("Lovelace")
                .encodedPassword("hash")
                .authorities(List.of(new SimpleGrantedAuthority(RydenAuthorities.PASSWORD_RESET_OTP)))
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, "123456", principal.getAuthorities()));
    }
}
