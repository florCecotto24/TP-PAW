package ar.edu.itba.paw.policy;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.models.domain.car.AvailabilityPeriod;

/** Backs {@link CarAvailabilityPolicy} with {@code app.listing.max-availability-forward-wall-days}. */
@Component
public final class CarAvailabilityPolicyImpl implements CarAvailabilityPolicy {

    private static final int FALLBACK_FORWARD_WALL_DAYS = 365;

    private final int maxAvailabilityForwardWallDays;

    @Autowired
    public CarAvailabilityPolicyImpl(final Environment environment) {
        this.maxAvailabilityForwardWallDays = resolveForwardWallDays(environment);
    }

    private static int resolveForwardWallDays(final Environment environment) {
        final Integer forward = environment.getProperty("app.listing.max-availability-forward-wall-days", Integer.class);
        if (forward != null && forward >= 1) {
            return forward;
        }
        return FALLBACK_FORWARD_WALL_DAYS;
    }

    @Override
    public void validateAvailabilityWithinPublishHorizon(
            final LocalDate referenceWallDay,
            final List<AvailabilityPeriod> periods) {
        Objects.requireNonNull(referenceWallDay, "referenceWallDay");
        if (periods == null || periods.isEmpty()) {
            return;
        }
        for (final AvailabilityPeriod period : periods) {
            if (period == null || !period.isValidOrder()) {
                continue;
            }
            validateEndWithinHorizon(referenceWallDay, period.getEndInclusive());
        }
    }

    @Override
    public void validateEndWithinHorizon(final LocalDate referenceWallDay, final LocalDate endInclusive) {
        if (endInclusive.isBefore(referenceWallDay)) {
            throw new CarValidationException(MessageKeys.CAR_AVAILABILITY_INCLUDES_PAST_DATES);
        }
        if (endInclusive.isAfter(referenceWallDay.plusDays(maxAvailabilityForwardWallDays))) {
            throw new CarValidationException(
                    MessageKeys.CAR_AVAILABILITY_BEYOND_PUBLISH_HORIZON,
                    maxAvailabilityForwardWallDays);
        }
    }
}
