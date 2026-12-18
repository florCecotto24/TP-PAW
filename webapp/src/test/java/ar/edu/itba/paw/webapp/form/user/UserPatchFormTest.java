package ar.edu.itba.paw.webapp.form.user;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The code requests of {@code PATCH /users/{id}} tell an explicit {@code "password": null} from an
 * absent password, so these tests deserialize real JSON instead of calling the setters.
 */
class UserPatchFormTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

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
}
