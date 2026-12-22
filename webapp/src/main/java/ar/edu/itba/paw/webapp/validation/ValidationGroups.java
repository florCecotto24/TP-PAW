package ar.edu.itba.paw.webapp.validation;

/**
 * Marker interfaces for Bean Validation {@code groups} (never implemented by types).
 * Use with {@link org.springframework.validation.annotation.Validated} on controller parameters.
 */
public final class ValidationGroups {

    private ValidationGroups() {
    }

    /** {@code POST /users} without a role or with {@code user}. */
    public interface OnRegistration {
    }

    /** Profile data update ({@code /profile} POST). */
    public interface OnProfileUpdate {
    }

    /** Profile password change ({@code /profile/password} POST). */
    public interface OnProfilePassword {
    }

    /** New password in the reset by code ({@code PATCH /users/{id}} with Basic email:code). */
    public interface OnPasswordReset {
    }

    /** Owner listing edit form ({@code /my-listings/{id}/edit}). */
    public interface OnListingEdit {
    }

    /** Publish car wizard submit ({@code /publish-car} POST). */
    public interface OnPublishCar {
    }

    public interface OnCreateListing {
    }

    /** {@code POST /cars/{id}/availabilities} with {@code kind: withdrawn}: only the dates matter. */
    public interface OnWithdrawAvailability {
    }

    /** {@code PATCH /cars/{id}/availabilities/{availabilityId}}: the fields sent; the absent ones are null. */
    public interface OnPatchAvailability {
    }

    /** Email verification submit ({@code /verify-email} POST). */
    public interface OnVerifyEmail {
    }

    /** Email verification code resend ({@code /verify-email/resend} POST). */
    public interface OnResendVerification {
    }

    /** {@code POST /users} with the {@code admin} role. */
    public interface OnCreateAdminUser {
    }
}
