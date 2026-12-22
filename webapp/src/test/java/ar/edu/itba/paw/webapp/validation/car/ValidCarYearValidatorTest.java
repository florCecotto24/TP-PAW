package ar.edu.itba.paw.webapp.validation.car;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import javax.validation.ConstraintValidatorContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;

import ar.edu.itba.paw.policy.CarValidationPolicy;

@ExtendWith(MockitoExtension.class)
class ValidCarYearValidatorTest {

    /** Still December 31, 2029 in the wall zone. */
    private static final Instant NEW_YEAR_IN_UTC = Instant.parse("2030-01-01T01:00:00Z");

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ConstraintValidatorContext context;

    private ValidCarYearValidator validator;

    @BeforeEach
    void setUp() {
        final CarValidationPolicy policy = CarValidationPolicy.fromValidatedConfiguration(1, 50, 50, 6, 7, 500, 1990);
        final StaticMessageSource messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        validator = new ValidCarYearValidator(policy, messages, Clock.fixed(NEW_YEAR_IN_UTC, ZoneOffset.UTC));
    }

    @ParameterizedTest
    @CsvSource({"1989, false", "1990, true", "2029, true", "2030, false"})
    void testAcceptsTheYearsFromTheMinimumToTheCurrentOneOfTheWallZone(final int year, final boolean expected) {
        // 1.Arrange — in setUp

        // 2.Act
        final boolean valid = validator.isValid(year, context);

        // 3.Assert
        Assertions.assertEquals(expected, valid);
    }
}
