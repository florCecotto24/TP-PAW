package ar.edu.itba.paw.exception.car;

/**
 * Publication availability row whose start date is before the first wall day allowed by rider pickup lead time.
 */
public final class AvailabilityRiderLeadViolationException extends CarValidationException {

    public AvailabilityRiderLeadViolationException(
            final String messageCode,
            final Object... messageArgs) {
        super(messageCode, messageArgs);
    }
}
