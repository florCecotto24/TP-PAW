package ar.edu.itba.paw.webapp.validation.user;

import javax.validation.ConstraintValidatorContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.support.StaticMessageSource;

import ar.edu.itba.paw.policy.UserValidationPolicy;
import ar.edu.itba.paw.webapp.form.user.PasswordResetForm;

class RegistrationPasswordRulesValidatorTest {

    private final StaticMessageSource messages = messages();
    private final RegistrationPasswordRulesValidator validator = new RegistrationPasswordRulesValidator(
            UserValidationPolicy.fromValidatedConfiguration(8, 72, 200, 50, 30, 500, "^[0-9+]+$"), messages);

    private static StaticMessageSource messages() {
        final StaticMessageSource source = new StaticMessageSource();
        source.setUseCodeAsDefaultMessage(true);
        return source;
    }

    private boolean valid(final String password) {
        final PasswordResetForm form = new PasswordResetForm();
        form.setPassword(password);
        form.setPasswordConfirm(password);
        final ConstraintValidatorContext context = Mockito.mock(ConstraintValidatorContext.class,
                Mockito.RETURNS_DEEP_STUBS);
        return validator.isValid(form, context);
    }

    @Test
    void testAccepts72AsciiCharacters() {
        // 1.Arrange
        final String password = "a".repeat(72);

        // 2.Act
        final boolean valid = valid(password);

        // 3.Assert
        Assertions.assertTrue(valid);
    }

    @Test
    void testRejects72CharactersThatTakeMoreThan72Bytes() {
        // 1.Arrange — 72 characters, 144 bytes
        final String password = "\u00e1".repeat(72);

        // 2.Act
        final boolean valid = valid(password);

        // 3.Assert
        Assertions.assertFalse(valid);
    }

    @Test
    void testRejects36CharactersOfFourBytes() {
        // 1.Arrange — 19 emoji are 76 bytes
        final String password = "\uD83D\uDE00".repeat(19);

        // 2.Act
        final boolean valid = valid(password);

        // 3.Assert
        Assertions.assertFalse(valid);
    }

    @Test
    void testAccepts36AccentedCharacters() {
        // 1.Arrange — 72 bytes exactly
        final String password = "\u00e1".repeat(36);

        // 2.Act
        final boolean valid = valid(password);

        // 3.Assert
        Assertions.assertTrue(valid);
    }
}
