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

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;

/**
 * The code requests of {@code PATCH /users/{id}} tell an explicit {@code "password": null} from an
 * absent password, so those tests deserialize real JSON instead of calling the setters. The
 * constraints read their limits from the context.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class UserPatchFormTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private Validator validator;

    @Test
    void testNullPasswordAloneRequestsPasswordReset() throws Exception {
        // 1.Arrange
        final String json = "{\"password\": null}";

        // 2.Act
        final UserPatchForm form = MAPPER.readValue(json, UserPatchForm.class);

        // 3.Assert
        Assertions.assertTrue(form.requestsPasswordReset());
    }

    @Test
    void testEmptyBodyDoesNotRequestPasswordReset() throws Exception {
        // 1.Arrange
        final String json = "{}";

        // 2.Act
        final UserPatchForm form = MAPPER.readValue(json, UserPatchForm.class);

        // 3.Assert
        Assertions.assertFalse(form.requestsPasswordReset());
    }

    @Test
    void testNullPasswordWithAnotherFieldDoesNotRequestPasswordReset() throws Exception {
        // 1.Arrange
        final String json = "{\"password\": null, \"forename\": \"Ada\"}";

        // 2.Act
        final UserPatchForm form = MAPPER.readValue(json, UserPatchForm.class);

        // 3.Assert
        Assertions.assertFalse(form.requestsPasswordReset());
    }

    @Test
    void testNewPasswordDoesNotRequestPasswordReset() throws Exception {
        // 1.Arrange
        final String json = "{\"password\": \"newPass12\", \"passwordConfirm\": \"newPass12\"}";

        // 2.Act
        final UserPatchForm form = MAPPER.readValue(json, UserPatchForm.class);

        // 3.Assert
        Assertions.assertFalse(form.requestsPasswordReset());
    }

    @Test
    void testEmailVerifiedFalseAloneRequestsVerificationCode() throws Exception {
        // 1.Arrange
        final String json = "{\"emailVerified\": false}";

        // 2.Act
        final UserPatchForm form = MAPPER.readValue(json, UserPatchForm.class);

        // 3.Assert
        Assertions.assertTrue(form.requestsVerificationCode());
    }

    @Test
    void testEmailVerifiedFalseWithNullPasswordRequestsNoVerificationCode() throws Exception {
        // 1.Arrange
        final String json = "{\"emailVerified\": false, \"password\": null}";

        // 2.Act
        final UserPatchForm form = MAPPER.readValue(json, UserPatchForm.class);

        // 3.Assert
        Assertions.assertFalse(form.requestsVerificationCode());
    }

    @Test
    void testEmailVerifiedTrueRequestsNoVerificationCode() throws Exception {
        // 1.Arrange
        final String json = "{\"emailVerified\": true}";

        // 2.Act
        final UserPatchForm form = MAPPER.readValue(json, UserPatchForm.class);

        // 3.Assert
        Assertions.assertFalse(form.requestsVerificationCode());
    }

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
