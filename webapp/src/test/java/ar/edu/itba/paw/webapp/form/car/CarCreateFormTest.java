package ar.edu.itba.paw.webapp.form.car;

import java.util.Set;
import java.util.stream.Collectors;

import javax.validation.Validator;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;

import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.validation.ValidationGroups;

/** The constraints of {@code POST /cars} with the configured limits. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarCreateFormTest {

    @Autowired
    private Validator validator;

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 366})
    void testAMinimumOutOfRangeIsRejected(final int days) {
        // 1.Arrange
        final CarCreateForm form = new CarCreateForm();
        form.setPlate("ABC123");
        form.setPowertrain("gasoline");
        form.setTransmission("manual");
        form.setMinimumRentalDays(days);

        // 2.Act
        final Set<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(Set.of("minimumRentalDays"), rejected);
    }

    private Set<String> rejectedFields(final CarCreateForm form) {
        return validator.validate(form, ValidationGroups.OnPublishCar.class).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }
}
