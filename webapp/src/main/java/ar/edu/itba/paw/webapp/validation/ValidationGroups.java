package ar.edu.itba.paw.webapp.validation;

/**
 * Marker interfaces for Bean Validation {@code groups} (never implemented by types).
 * {@code FormValidationSupport} validates a request body with the ones that apply to it.
 */
public final class ValidationGroups {

    private ValidationGroups() {
    }

    /** {@code POST /users} without a role or with {@code user}. */
    public interface OnRegistration {
    }

    /** Password change by the signed-in user ({@code PATCH /users/{id}}). */
    public interface OnProfilePassword {
    }

    /** New password in the reset by code ({@code PATCH /users/{id}} with Basic email:code). */
    public interface OnPasswordReset {
    }

    /** {@code POST /cars}. */
    public interface OnPublishCar {
    }

    /** {@code POST /cars/{id}/availabilities} that offers days. */
    public interface OnCreateListing {
    }

    /** {@code POST /cars/{id}/availabilities} with {@code kind: withdrawn}: only the dates matter. */
    public interface OnWithdrawAvailability {
    }

    /** {@code PATCH /cars/{id}/availabilities/{availabilityId}}: the fields sent; the absent ones are null. */
    public interface OnPatchAvailability {
    }

    /** {@code POST /users} with the {@code admin} role. */
    public interface OnCreateAdminUser {
    }
}
