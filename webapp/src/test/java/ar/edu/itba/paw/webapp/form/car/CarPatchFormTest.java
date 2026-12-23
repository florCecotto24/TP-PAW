package ar.edu.itba.paw.webapp.form.car;

import java.util.Set;
import java.util.stream.Collectors;

import javax.validation.Validator;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;

import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;

/** The constraints of {@code PATCH /cars/{id}} with the configured limits. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarPatchFormTest {

    private static final int DESCRIPTION_COLUMN_LENGTH = 200;

    @Autowired
    private Validator validator;

    @Test
    void testADescriptionLongerThanItsColumnIsRejected() {
        // 1.Arrange
        final CarPatchForm form = new CarPatchForm();
        form.setDescription("x".repeat(DESCRIPTION_COLUMN_LENGTH + 1));

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of("description"), rejected);
    }

    @Test
    void testADescriptionThatFillsItsColumnIsAccepted() {
        // 1.Arrange
        final CarPatchForm form = new CarPatchForm();
        form.setDescription("x".repeat(DESCRIPTION_COLUMN_LENGTH));

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of(), rejected);
    }

    @Test
    void testAnEmptyDescriptionIsAcceptedBecauseItClearsTheText() {
        // 1.Arrange
        final CarPatchForm form = new CarPatchForm();
        form.setDescription("");

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of(), rejected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "parked"})
    void testABlankOrUnknownStatusIsRejected(final String status) {
        // 1.Arrange
        final CarPatchForm form = new CarPatchForm();
        form.setStatus(status);
        form.setDescription("Updated");

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of("status"), rejected);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 366})
    void testAMinimumOutOfRangeIsRejected(final int days) {
        // 1.Arrange
        final CarPatchForm form = new CarPatchForm();
        form.setMinimumRentalDays(days);

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of("minimumRentalDays"), rejected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/brands/1", "/models/7", "/brands/1/models/0", "Cronos"})
    void testAUrnThatIsNotOfAModelIsRejected(final String modelUri) {
        // 1.Arrange
        final CarPatchForm form = new CarPatchForm();
        form.setModelUri(modelUri);

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of("modelUri"), rejected);
    }

    @Test
    void testAModelAloneIsAPatch() {
        // 1.Arrange
        final CarPatchForm form = new CarPatchForm();
        form.setModelUri("/brands/2/models/7");

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of(), rejected);
    }

    @ParameterizedTest
    @CsvSource({"30, true", "31, false"})
    void testTheMinimumRentalCannotBeLongerThanAReservation(final int days, final boolean accepted) {
        // 1.Arrange - a reservation is billed 30 days at most
        final CarPatchForm form = new CarPatchForm();
        form.setMinimumRentalDays(days);

        // 2.Act
        final boolean valid = validator.validateProperty(form, "minimumRentalDays").isEmpty();

        // 3.Assert
        Assertions.assertEquals(accepted, valid);
    }

    private Set<String> rejectedFields(final CarPatchForm form) {
        return validator.validate(form).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }
}
