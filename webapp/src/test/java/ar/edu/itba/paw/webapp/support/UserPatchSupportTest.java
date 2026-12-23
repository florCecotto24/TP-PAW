package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;


import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.models.dto.profile.UserPatchCommand;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.webapp.form.user.UserPatchForm;
import ar.edu.itba.paw.webapp.security.auth.AccountCodeAuthenticationToken;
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
        final UserPatchCommand command = newPasswordCommand().build();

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
        final UserPatchCommand command = newPasswordCommand().forename("Ada").build();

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
        final UserPatchCommand command = newPasswordCommand().blocked(Boolean.TRUE).build();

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
        final UserPatchCommand command = UserPatchCommand.builder()
                .passwordChange("oldPass12", "newPass12", "newPass12").build();

        // 2.Act / 3.Assert
        assertThrows(AccessDeniedException.class, () -> support.assertPasswordResetOtpPatchAllowed(form, command));
    }

    @Test
    void testNormalAuthenticationKeepsProfilePatchAllowedForServiceAuthorization() {
        // 1.Arrange
        final UserPatchForm form = new UserPatchForm();
        form.setForename("Ada");
        final UserPatchCommand command = UserPatchCommand.builder().forename("Ada").build();

        // 2.Act / 3.Assert
        assertDoesNotThrow(() -> support.assertPasswordResetOtpPatchAllowed(form, command));
    }

    @Test
    void testPasswordResetOtpRejectsEmailVerification() {
        // 1.Arrange
        setPasswordResetOtpAuthentication();
        final UserPatchForm form = new UserPatchForm();
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        form.setEmailVerified(Boolean.TRUE);
        final UserPatchCommand command = newPasswordCommand().build();

        // 2.Act / 3.Assert
        assertThrows(AccessDeniedException.class, () -> support.assertPasswordResetOtpPatchAllowed(form, command));
    }

    @Test
    void testEmailVerificationOtpAllowsEmailVerifiedTrueAlone() {
        // 1.Arrange
        setCodeAuthentication(RydenAuthorities.EMAIL_VERIFICATION_OTP);
        final UserPatchForm form = verifiedForm(Boolean.TRUE);
        final UserPatchCommand command = UserPatchCommand.builder().build();

        // 2.Act / 3.Assert
        assertDoesNotThrow(() -> support.assertEmailVerificationOtpPatchAllowed(form, command));
    }

    @Test
    void testEmailVerificationOtpRejectsEmailVerifiedFalse() {
        // 1.Arrange
        setCodeAuthentication(RydenAuthorities.EMAIL_VERIFICATION_OTP);
        final UserPatchForm form = verifiedForm(Boolean.FALSE);
        final UserPatchCommand command = UserPatchCommand.builder().build();

        // 2.Act / 3.Assert
        assertThrows(AccessDeniedException.class, () -> support.assertEmailVerificationOtpPatchAllowed(form, command));
    }

    @Test
    void testEmailVerificationOtpRejectsAPasswordChange() {
        // 1.Arrange
        setCodeAuthentication(RydenAuthorities.EMAIL_VERIFICATION_OTP);
        final UserPatchForm form = verifiedForm(Boolean.TRUE);
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        final UserPatchCommand command = newPasswordCommand().build();

        // 2.Act / 3.Assert
        assertThrows(AccessDeniedException.class, () -> support.assertEmailVerificationOtpPatchAllowed(form, command));
    }

    @Test
    void testEmailVerificationOtpRejectsProfileFields() {
        // 1.Arrange
        setCodeAuthentication(RydenAuthorities.EMAIL_VERIFICATION_OTP);
        final UserPatchForm form = verifiedForm(Boolean.TRUE);
        form.setForename("Ada");
        final UserPatchCommand command = UserPatchCommand.builder().forename("Ada").build();

        // 2.Act / 3.Assert
        assertThrows(AccessDeniedException.class, () -> support.assertEmailVerificationOtpPatchAllowed(form, command));
    }

    @Test
    void testToPatchCommandReadsTheRoleWhateverItsCase() {
        // 1.Arrange
        final UserPatchForm form = new UserPatchForm();
        form.setRole(" Admin ");

        // 2.Act
        final UserPatchCommand command = support.toPatchCommand(form);

        // 3.Assert
        assertEquals(UserRole.ADMIN, command.getRole());
    }

    private static UserPatchCommand.Builder newPasswordCommand() {
        return UserPatchCommand.builder().passwordChange(null, "newPass12", "newPass12");
    }

    private static UserPatchForm verifiedForm(final Boolean emailVerified) {
        final UserPatchForm form = new UserPatchForm();
        form.setEmailVerified(emailVerified);
        return form;
    }

    private static void setPasswordResetOtpAuthentication() {
        setCodeAuthentication(RydenAuthorities.PASSWORD_RESET_OTP);
    }

    private static void setCodeAuthentication(final String authority) {
        final RydenUserDetails principal = RydenUserDetails.builder()
                .userId(7L)
                .email("user@example.com")
                .forename("Ada")
                .surname("Lovelace")
                .encodedPassword("hash")
                .authorities(List.of(new SimpleGrantedAuthority(authority)))
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new AccountCodeAuthenticationToken(principal, "123456"));
    }
}
