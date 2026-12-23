package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.profile.UserPatchCommand;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.form.user.UserPatchForm;
import ar.edu.itba.paw.webapp.security.auth.AccountCodeAuthenticationToken;
import ar.edu.itba.paw.webapp.security.auth.RydenAuthorities;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

@ExtendWith(MockitoExtension.class)
class UserPatchSupportTest {

    @Mock
    private UserService userService;

    private UserPatchSupport support;

    @BeforeEach
    void setUp() {
        final UserResourceAccess userResourceAccess = new UserResourceAccess(null, userService);
        support = new UserPatchSupport(userService, null, null, null, null, null, userResourceAccess);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testApplyRejectsUnauthorizedEmailVerificationPatch() {
        // 1.Arrange
        setCodeAuthentication(RydenAuthorities.EMAIL_VERIFICATION_OTP);
        final UserPatchForm form = new UserPatchForm();
        form.setEmailVerified(Boolean.TRUE);
        form.setForename("Ada");

        // 2.Act / 3.Assert
        assertThrows(AccessDeniedException.class, () -> support.apply(7L, form, null, null, null, null));
    }

    @Test
    void testApplyRejectsUnauthorizedPasswordResetPatch() {
        // 1.Arrange
        setCodeAuthentication(RydenAuthorities.PASSWORD_RESET_OTP);
        final UserPatchForm form = new UserPatchForm();
        form.setPassword("newPass12");
        form.setPasswordConfirm("newPass12");
        form.setForename("Ada");
        Mockito.when(userService.getUserById(7L))
                .thenReturn(Optional.of(User.identities(7L, "user@example.com", "Ada", "Lovelace")));

        // 2.Act / 3.Assert
        assertThrows(AccessDeniedException.class, () -> support.apply(7L, form, null, null, null, null));
    }

    @Test
    void testApplyRejectsEmailVerifiedFromSignedInSession() {
        // 1.Arrange
        final RydenUserDetails viewer = RydenUserDetails.builder()
                .userId(7L)
                .email("user@example.com")
                .authorities(List.of())
                .build();
        final UserPatchForm form = new UserPatchForm();
        form.setEmailVerified(Boolean.TRUE);

        // 2.Act / 3.Assert
        assertThrows(AccessDeniedException.class, () -> support.apply(7L, form, viewer, null, null, null));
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
