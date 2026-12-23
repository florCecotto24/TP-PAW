package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.profile.UserPatchCommand;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.form.user.UserPatchForm;
import ar.edu.itba.paw.webapp.security.auth.AccountCodeAuthenticationToken;
import ar.edu.itba.paw.webapp.security.auth.RydenAuthorities;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Authz predicates for user resources (401/403 intent): self vs stranger vs admin.
 * Complements {@link ar.edu.itba.paw.webapp.security.PreAuthorizeMethodSecurityTest}
 * without duplicating the CGLIB/@PreAuthorize wiring smoke.
 */
@ExtendWith(MockitoExtension.class)
class UserResourceAccessTest {

    @Mock
    private ReservationService reservationService;

    @Mock
    private UserService userService;

    @InjectMocks
    private UserResourceAccess access;

    private RydenUserDetails self;
    private RydenUserDetails stranger;

    @BeforeEach
    void setUp() {
        self = viewer(10L);
        stranger = viewer(99L);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testIsSelfForTheOwnProfile() {
        // 1.Arrange — viewer {@code self} (id 10) from {@link #setUp}

        // 2.Act
        final boolean isSelf = access.isSelf(10L, self);

        // 3.Assert
        assertTrue(isSelf);
    }

    @Test
    void testIsNotSelfForTheProfileOfAnother() {
        // 1.Arrange — viewer {@code stranger} (id 99) from {@link #setUp}

        // 2.Act
        final boolean isSelf = access.isSelf(10L, stranger);

        // 3.Assert
        assertFalse(isSelf);
    }

    @Test
    void testIsNotSelfWithoutASession() {
        // 1.Arrange / 2.Act
        final boolean isSelf = access.isSelf(10L, null);

        // 3.Assert
        assertFalse(isSelf);
    }

    @Test
    void testSelfCanAccessOwnProfile() {
        // 1.Arrange — viewer {@code self} (id 10) from {@link #setUp}

        // 2.Act
        final boolean allowed = access.isSelfOrAdmin(10L, self);

        // 3.Assert
        assertTrue(allowed);
    }

    @Test
    void testStrangerCannotAccessOtherProfile() {
        // 1.Arrange — viewer {@code stranger} (id 99) from {@link #setUp}; no admin in SecurityContext

        // 2.Act
        final boolean allowed = access.isSelfOrAdmin(10L, stranger);

        // 3.Assert
        assertFalse(allowed);
    }

    @Test
    void testAnonymousViewerIsDenied() {
        // 1.Arrange / 2.Act
        final boolean allowed = access.isSelfOrAdmin(10L, null);

        // 3.Assert
        assertFalse(allowed);
    }

    @Test
    void testContactIsVisibleToWhoeverSharesAReservation() {
        // 1.Arrange
        Mockito.when(reservationService.existsReservationBetween(99L, 10L)).thenReturn(true);

        // 2.Act
        final boolean visible = access.canViewContact(10L, stranger);

        // 3.Assert
        assertTrue(visible);
    }

    @Test
    void testContactIsHiddenWithoutAReservationInCommon() {
        // 1.Arrange
        Mockito.when(reservationService.existsReservationBetween(99L, 10L)).thenReturn(false);
        Mockito.when(userService.getUserById(10L))
                .thenReturn(Optional.of(User.identities(10L, "u@example.com", "A", "B")));

        // 2.Act
        final boolean visible = access.canViewContact(10L, stranger);

        // 3.Assert
        assertFalse(visible);
    }

    @Test
    void testAdminIsRecognizedByTheirAuthority() {
        // 1.Arrange
        signInAsAdmin();

        // 2.Act
        final boolean admin = access.isAdmin();

        // 3.Assert
        assertTrue(admin);
    }

    @Test
    void testAdminCanAccessOtherProfile() {
        // 1.Arrange
        signInAsAdmin();

        // 2.Act
        final boolean allowed = access.isSelfOrAdmin(10L, stranger);

        // 3.Assert
        assertTrue(allowed);
    }

    @Test
    void testVerificationCodeAllowsEmailVerifiedTrueAlone() {
        // 1.Arrange
        setCodeAuthentication(7L, RydenAuthorities.EMAIL_VERIFICATION_OTP);
        final UserPatchForm form = verifiedForm(Boolean.TRUE);
        final UserPatchCommand command = UserPatchCommand.builder().build();

        // 2.Act / 3.Assert
        assertTrue(access.canVerifyEmailWithCode(7L, form, command));
    }

    @Test
    void testVerificationCodeRejectsAnotherAccount() {
        // 1.Arrange
        setCodeAuthentication(7L, RydenAuthorities.EMAIL_VERIFICATION_OTP);
        final UserPatchForm form = verifiedForm(Boolean.TRUE);
        final UserPatchCommand command = UserPatchCommand.builder().build();

        // 2.Act / 3.Assert
        assertFalse(access.canVerifyEmailWithCode(8L, form, command));
    }

    @Test
    void testVerificationCodeRejectsEmailVerifiedFalse() {
        // 1.Arrange
        setCodeAuthentication(7L, RydenAuthorities.EMAIL_VERIFICATION_OTP);
        final UserPatchForm form = verifiedForm(Boolean.FALSE);
        final UserPatchCommand command = UserPatchCommand.builder().build();

        // 2.Act / 3.Assert
        assertFalse(access.canVerifyEmailWithCode(7L, form, command));
    }

    @Test
    void testVerificationCodeRejectsPasswordChange() {
        // 1.Arrange
        setCodeAuthentication(7L, RydenAuthorities.EMAIL_VERIFICATION_OTP);
        final UserPatchForm form = verifiedForm(Boolean.TRUE);
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        final UserPatchCommand command = newPasswordCommand().build();

        // 2.Act / 3.Assert
        assertFalse(access.canVerifyEmailWithCode(7L, form, command));
    }

    @Test
    void testVerificationCodeRejectsProfileFields() {
        // 1.Arrange
        setCodeAuthentication(7L, RydenAuthorities.EMAIL_VERIFICATION_OTP);
        final UserPatchForm form = verifiedForm(Boolean.TRUE);
        form.setForename("Ada");
        final UserPatchCommand command = newPasswordCommand().forename("Ada").build();

        // 2.Act / 3.Assert
        assertFalse(access.canVerifyEmailWithCode(7L, form, command));
    }

    @Test
    void testVerificationCodeRejectsAdminFields() {
        // 1.Arrange
        setCodeAuthentication(7L, RydenAuthorities.EMAIL_VERIFICATION_OTP);
        final UserPatchForm form = verifiedForm(Boolean.TRUE);
        form.setBlocked(Boolean.TRUE);
        final UserPatchCommand command = UserPatchCommand.builder().blocked(Boolean.TRUE).build();

        // 2.Act / 3.Assert
        assertFalse(access.canVerifyEmailWithCode(7L, form, command));
    }

    @Test
    void testPasswordResetCodeAllowsPasswordAndConfirmationOnly() {
        // 1.Arrange
        setCodeAuthentication(7L, RydenAuthorities.PASSWORD_RESET_OTP);
        final UserPatchForm form = new UserPatchForm();
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        final UserPatchCommand command = newPasswordCommand().build();

        // 2.Act / 3.Assert
        assertTrue(access.canResetPasswordWithCode(7L, form, command));
    }

    @Test
    void testPasswordResetCodeRejectsAnotherAccount() {
        // 1.Arrange
        setCodeAuthentication(7L, RydenAuthorities.PASSWORD_RESET_OTP);
        final UserPatchForm form = new UserPatchForm();
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        final UserPatchCommand command = newPasswordCommand().build();

        // 2.Act / 3.Assert
        assertFalse(access.canResetPasswordWithCode(8L, form, command));
    }

    @Test
    void testPasswordResetCodeRejectsProfileFields() {
        // 1.Arrange
        setCodeAuthentication(7L, RydenAuthorities.PASSWORD_RESET_OTP);
        final UserPatchForm form = new UserPatchForm();
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        form.setForename("Ada");
        final UserPatchCommand command = newPasswordCommand().forename("Ada").build();

        // 2.Act / 3.Assert
        assertFalse(access.canResetPasswordWithCode(7L, form, command));
    }

    @Test
    void testPasswordResetCodeRejectsAdminFields() {
        // 1.Arrange
        setCodeAuthentication(7L, RydenAuthorities.PASSWORD_RESET_OTP);
        final UserPatchForm form = new UserPatchForm();
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        form.setBlocked(Boolean.TRUE);
        final UserPatchCommand command = newPasswordCommand().blocked(Boolean.TRUE).build();

        // 2.Act / 3.Assert
        assertFalse(access.canResetPasswordWithCode(7L, form, command));
    }

    @Test
    void testPasswordResetCodeRejectsCurrentPasswordField() {
        // 1.Arrange
        setCodeAuthentication(7L, RydenAuthorities.PASSWORD_RESET_OTP);
        final UserPatchForm form = new UserPatchForm();
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        form.setCurrentPassword("oldPass12");
        final UserPatchCommand command = UserPatchCommand.builder()
                .passwordChange("oldPass12", "newPass12", "newPass12").build();

        // 2.Act / 3.Assert
        assertFalse(access.canResetPasswordWithCode(7L, form, command));
    }

    @Test
    void testPasswordResetCodeRejectsEmailVerification() {
        // 1.Arrange
        setCodeAuthentication(7L, RydenAuthorities.PASSWORD_RESET_OTP);
        final UserPatchForm form = verifiedForm(Boolean.TRUE);
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        final UserPatchCommand command = newPasswordCommand().build();

        // 2.Act / 3.Assert
        assertFalse(access.canResetPasswordWithCode(7L, form, command));
    }

    @Test
    void testSignedInUserCanPatchOwnProfilePasswordAndCbu() {
        // 1.Arrange
        final UserPatchForm form = new UserPatchForm();
        final UserPatchCommand command = UserPatchCommand.builder()
                .about("Hello")
                .cbu("2850590940090418135201")
                .passwordChange("oldPass12", "newPass12", "newPass12")
                .build();

        // 2.Act / 3.Assert
        assertTrue(access.canPatchSignedInUser(10L, form, command, self));
    }

    @Test
    void testSignedInUserCannotSetEmailVerified() {
        // 1.Arrange
        final UserPatchForm form = verifiedForm(Boolean.TRUE);
        final UserPatchCommand command = UserPatchCommand.builder().build();

        // 2.Act / 3.Assert
        assertFalse(access.canPatchSignedInUser(10L, form, command, self));
    }

    @Test
    void testSignedInNonAdminCannotSetAdminFieldsEvenWithPassword() {
        // 1.Arrange
        final UserPatchForm form = new UserPatchForm();
        final UserPatchCommand command = UserPatchCommand.builder()
                .role(UserRole.ADMIN)
                .passwordChange("oldPass12", "newPass12", "newPass12")
                .build();

        // 2.Act / 3.Assert
        assertFalse(access.canPatchSignedInUser(10L, form, command, self));
    }

    @Test
    void testSignedInStrangerCannotEditAnotherUsersProfileOrPassword() {
        // 1.Arrange
        final UserPatchForm form = new UserPatchForm();
        final UserPatchCommand command = UserPatchCommand.builder()
                .about("Mine now")
                .passwordChange("oldPass12", "newPass12", "newPass12")
                .build();

        // 2.Act / 3.Assert
        assertFalse(access.canPatchSignedInUser(10L, form, command, stranger));
    }

    @Test
    void testSignedInAdminCannotChangeAnotherUsersPassword() {
        // 1.Arrange
        signInAsAdmin();
        final UserPatchForm form = new UserPatchForm();
        final UserPatchCommand command = UserPatchCommand.builder()
                .about("Moderated")
                .passwordChange("oldPass12", "newPass12", "newPass12")
                .build();

        // 2.Act / 3.Assert
        assertFalse(access.canPatchSignedInUser(10L, form, command, stranger));
    }

    @Test
    void testSignedInAdminCannotChangeAnotherUsersCbu() {
        // 1.Arrange
        signInAsAdmin();
        final UserPatchForm form = new UserPatchForm();
        final UserPatchCommand command = UserPatchCommand.builder()
                .cbu("2850590940090418135201")
                .build();

        // 2.Act / 3.Assert
        assertFalse(access.canPatchSignedInUser(10L, form, command, stranger));
    }

    @Test
    void testCurrentAdminCanEditAnotherUsersProfileAndAdminFields() {
        // 1.Arrange
        signInAsAdmin();
        Mockito.when(userService.findRolesForUser(99L)).thenReturn(List.of(UserRole.ADMIN));
        final UserPatchForm form = new UserPatchForm();
        final UserPatchCommand command = UserPatchCommand.builder()
                .about("Moderated")
                .blocked(Boolean.TRUE)
                .build();

        // 2.Act / 3.Assert
        assertTrue(access.canPatchSignedInUser(10L, form, command, stranger));
    }

    @Test
    void testDemotedAdminCannotEditAnotherUsersAdminFields() {
        // 1.Arrange — authority is still in the SecurityContext, but the database no longer has ADMIN.
        signInAsAdmin();
        Mockito.when(userService.findRolesForUser(99L)).thenReturn(List.of(UserRole.USER));
        final UserPatchForm form = new UserPatchForm();
        final UserPatchCommand command = UserPatchCommand.builder().role(UserRole.ADMIN).build();

        // 2.Act / 3.Assert
        assertFalse(access.canPatchSignedInUser(10L, form, command, stranger));
    }

    private static void signInAsAdmin() {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(
                        "admin@example.com",
                        "x",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    private static void setCodeAuthentication(final long userId, final String authority) {
        final RydenUserDetails principal = RydenUserDetails.builder()
                .userId(userId)
                .email("user@example.com")
                .forename("Ada")
                .surname("Lovelace")
                .encodedPassword("hash")
                .authorities(List.of(new SimpleGrantedAuthority(authority)))
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new AccountCodeAuthenticationToken(principal, "123456"));
    }

    private static UserPatchCommand.Builder newPasswordCommand() {
        return UserPatchCommand.builder().passwordChange(null, "newPass12", "newPass12");
    }

    private static UserPatchForm verifiedForm(final Boolean emailVerified) {
        final UserPatchForm form = new UserPatchForm();
        form.setEmailVerified(emailVerified);
        return form;
    }

    private static RydenUserDetails viewer(final long userId) {
        return RydenUserDetails.builder().userId(userId).email("u@example.com").authorities(List.of()).build();
    }
}
