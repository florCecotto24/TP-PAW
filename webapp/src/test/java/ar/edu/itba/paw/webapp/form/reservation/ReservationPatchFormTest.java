package ar.edu.itba.paw.webapp.form.reservation;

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

/** The constraints of {@code PATCH /reservations/{id}}: a field that is sent cannot be blank. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ReservationPatchFormTest {

    @Autowired
    private Validator validator;

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void testABlankFieldIsRejected(final String blank) {
        // 1.Arrange
        final ReservationPatchForm form = new ReservationPatchForm();
        form.setCarReturned(true);
        form.setStatus(blank);
        form.setStartDate(blank);
        form.setEndDate(blank);

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of("status", "startDate", "endDate"), rejected);
    }

    @Test
    void testTwoActionsInOneBodyAreRejected() {
        // 1.Arrange
        final ReservationPatchForm form = new ReservationPatchForm();
        form.setStatus("cancelled_by_rider");
        form.setStartDate("2030-06-01T10:00:00Z");
        form.setEndDate("2030-06-02T18:00:00Z");

        // 2.Act
        final Set<String> messages = messages(form);

        // 3.Assert
        Assertions.assertEquals(Set.of("{validation.reservation.patch.singleAction}"), messages);
    }

    @ParameterizedTest
    @CsvSource({"2030-06-01T10:00:00Z, , endDate", ", 2030-06-02T18:00:00Z, startDate"})
    void testADateSentAloneIsRejectedOnTheMissingOne(
            final String startDate, final String endDate, final String missing) {
        // 1.Arrange
        final ReservationPatchForm form = new ReservationPatchForm();
        form.setStartDate(startDate);
        form.setEndDate(endDate);

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of(missing), rejected);
    }

    @Test
    void testUnmarkingTheReturnIsRejected() {
        // 1.Arrange
        final ReservationPatchForm form = new ReservationPatchForm();
        form.setCarReturned(false);

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertTrue(rejected.contains("carReturned"));
    }

    @Test
    void testOneActionIsAccepted() {
        // 1.Arrange
        final ReservationPatchForm form = new ReservationPatchForm();
        form.setCarReturned(true);

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertTrue(rejected.isEmpty());
    }

    private Set<String> messages(final ReservationPatchForm form) {
        return validator.validate(form).stream()
                .map(violation -> violation.getMessageTemplate())
                .collect(Collectors.toSet());
    }

    private Set<String> rejectedFields(final ReservationPatchForm form) {
        return validator.validate(form).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }
}
