package ar.edu.itba.paw.webapp.validation.user;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.form.user.UserPatchForm;

class UserPatchRequestsAloneValidatorTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final UserPatchRequestsAloneValidator validator = new UserPatchRequestsAloneValidator();

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"password\": null}",
        "{\"emailVerified\": false}",
        "{\"forename\": \"Ada\"}",
        "{\"password\": \"newPass12\", \"currentPassword\": \"oldPass12\"}"
    })
    void testCodeRequestsAloneAndOrdinaryUpdatesAreValid(final String json) throws Exception {
        // 1.Arrange
        final UserPatchForm form = MAPPER.readValue(json, UserPatchForm.class);

        // 2.Act
        final boolean valid = validator.isValid(form, null);

        // 3.Assert
        Assertions.assertTrue(valid);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"emailVerified\": true}",
        "{\"emailVerified\": false, \"forename\": \"Ada\"}",
        "{\"password\": null, \"forename\": \"Ada\"}",
        "{\"password\": null, \"emailVerified\": false}"
    })
    void testCodeRequestsMixedWithOtherFieldsAreInvalid(final String json) throws Exception {
        // 1.Arrange
        final UserPatchForm form = MAPPER.readValue(json, UserPatchForm.class);

        // 2.Act
        final boolean valid = validator.isValid(form, null);

        // 3.Assert
        Assertions.assertFalse(valid);
    }
}
