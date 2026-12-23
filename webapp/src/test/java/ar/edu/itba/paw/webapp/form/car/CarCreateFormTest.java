package ar.edu.itba.paw.webapp.form.car;

import java.time.Year;
import java.util.List;

import javax.validation.Validator;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;

import ar.edu.itba.paw.models.util.time.AppTimezone;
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
        final CarCreateForm form = validForm();
        form.setMinimumRentalDays(days);

        // 2.Act
        final List<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(List.of("minimumRentalDays"), rejected);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 1800, 1885})
    void testAYearBeforeTheFloorIsRejected(final int year) {
        // 1.Arrange
        final CarCreateForm form = validForm();
        form.setYear(year);

        // 2.Act
        final List<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(List.of("year"), rejected);
    }

    @Test
    void testNextYearIsRejected() {
        // 1.Arrange
        final CarCreateForm form = validForm();
        form.setYear(currentYear() + 1);

        // 2.Act
        final List<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(List.of("year"), rejected);
    }

    @Test
    void testTheCurrentYearIsAccepted() {
        // 1.Arrange
        final CarCreateForm form = validForm();
        form.setYear(currentYear());

        // 2.Act
        final List<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(List.of(), rejected);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = 1886)
    void testTheFirstYearAndNoYearAreAccepted(final Integer year) {
        // 1.Arrange
        final CarCreateForm form = validForm();
        form.setYear(year);

        // 2.Act
        final List<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(List.of(), rejected);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "nope", "/brands/1", "/models/1", "/brands/1/models", "/brands/1/models/0", "/brands/0/models/1",
        "/brands/1/models/99999999999999999999", "/brands/1/models/1 2", "/cars/1/models/1"})
    void testAModelUriThatIsNotAModelIsRejected(final String modelUri) {
        // 1.Arrange
        final CarCreateForm form = validForm();
        form.setModelUri(modelUri);

        // 2.Act
        final List<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(List.of("modelUri"), rejected);
    }

    @Test
    void testBrandModelAndTypeReplaceTheModelUri() {
        // 1.Arrange
        final CarCreateForm form = namedModelForm("Toyota", "Corolla", "sedan");

        // 2.Act
        final List<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(List.of(), rejected);
    }

    @ParameterizedTest
    @CsvSource({
            "' ', Corolla, sedan, brandName",
            "Toyota, ' ', sedan, modelName",
            "Toyota, Corolla, ' ', type",
            "Toyota, Corolla, spaceship, type"
    })
    void testWithoutAModelUriEachPartOfTheModelIsRejectedOnce(
            final String brand, final String model, final String type, final String field) {
        // 1.Arrange
        final CarCreateForm form = namedModelForm(brand, model, type);

        // 2.Act
        final List<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(List.of(field), rejected);
    }

    @ParameterizedTest
    @CsvSource({
            "T, Corolla, brandName",
            "A brand name of 31 characters !, Corolla, brandName",
            "Toyota, A model name of 31 characters !, modelName"
    })
    void testABrandOrModelNameOutOfItsLengthIsRejected(final String brand, final String model, final String field) {
        // 1.Arrange
        final CarCreateForm form = namedModelForm(brand, model, "sedan");

        // 2.Act
        final List<String> rejected = rejectedFields(form);

        // 3.Assert
        Assertions.assertEquals(List.of(field), rejected);
    }

    private static CarCreateForm validForm() {
        final CarCreateForm form = new CarCreateForm();
        form.setPlate("ABC123");
        form.setPowertrain("gasoline");
        form.setTransmission("manual");
        form.setModelUri("/brands/2/models/1");
        return form;
    }

    private static CarCreateForm namedModelForm(final String brand, final String model, final String type) {
        final CarCreateForm form = validForm();
        form.setModelUri(null);
        form.setBrandName(brand);
        form.setModelName(model);
        form.setType(type);
        return form;
    }

    private static int currentYear() {
        return Year.now(AppTimezone.WALL_ZONE).getValue();
    }

    private List<String> rejectedFields(final CarCreateForm form) {
        return validator.validate(form, ValidationGroups.OnPublishCar.class).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .toList();
    }
}
