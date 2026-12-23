package ar.edu.itba.paw.webapp.form.user;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.validation.Validator;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;

import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;

/** Constraints of the {@code PATCH /users/{id}} body; they read their limits from the context. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class UserPatchFormTest {

    @Autowired
    private Validator validator;

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\u2003"})
    void testARequiredFieldCannotBeSentBlank(final String blank) {
        // 1.Arrange
        final UserPatchForm form = new UserPatchForm();
        form.setForename(blank);
        form.setSurname(blank);
        form.setRole(blank);
        form.setLatestLocale(blank);

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of("forename", "surname", "role", "latestLocale"), rejected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"<b>x</b>", "Ana: Maria", "Ana\nMaria", "Ana\r\nMaria"})
    void testANameWithPunctuationOrALineBreakIsRejected(final String name) {
        // 1.Arrange
        final UserPatchForm form = new UserPatchForm();
        form.setForename(name);
        form.setSurname(name);

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of("forename", "surname"), rejected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Maria", "Mar\u00eda Jos\u00e9", "N\u00fa\u00f1ez 2"})
    void testANameOfLettersDigitsAndSpacesIsAccepted(final String name) {
        // 1.Arrange
        final UserPatchForm form = new UserPatchForm();
        form.setForename(name);
        form.setSurname(name);

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of(), rejected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"fr", "xx-YY", "not a locale"})
    void testAnUnsupportedLocaleIsRejected(final String tag) {
        // 1.Arrange
        final UserPatchForm form = new UserPatchForm();
        form.setLatestLocale(tag);

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of("latestLocale"), rejected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"es", "en", "es-AR", "en_US"})
    void testASupportedLocaleIsAccepted(final String tag) {
        // 1.Arrange
        final UserPatchForm form = new UserPatchForm();
        form.setLatestLocale(tag);

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of(), rejected);
    }

    @Test
    void testAbsentFieldsAreAccepted() {
        // 1.Arrange
        final UserPatchForm form = new UserPatchForm();

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of(), rejected);
    }

    private Set<String> rejectedFields(final UserPatchForm form) {
        return Stream.of("forename", "surname", "role", "latestLocale")
                .filter(field -> !validator.validateProperty(form, field).isEmpty())
                .collect(Collectors.toSet());
    }
}
