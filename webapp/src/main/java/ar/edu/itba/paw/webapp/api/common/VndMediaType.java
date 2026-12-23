package ar.edu.itba.paw.webapp.api.common;

/**
 * Vendor MIME types for REST content negotiation ({@code application/vnd.paw.*}).
 * Mirrors {@code openapi.yaml}.
 */
public final class VndMediaType {

    public static final String API_V1_JSON = "application/vnd.paw.api.v1+json";
    public static final String CLIENT_CONFIG_V1_JSON = "application/vnd.paw.config.v1+json";
    public static final String USER_V1_JSON = "application/vnd.paw.user.v1+json";
    /** A user's favorite mark on a car ({@code /users/{id}/favorites/{carId}}). */
    public static final String FAVORITE_V1_JSON = "application/vnd.paw.favorite.v1+json";
    public static final String FAVORITE_LIST_V1_JSON = "application/vnd.paw.favorite.list.v1+json";
    /** Body of {@code POST /users}: it has fields (password, role) that no representation of a user has. */
    public static final String USER_CREATE_V1_JSON = "application/vnd.paw.user.create.v1+json";
    public static final String USER_PRIVATE_V1_JSON = "application/vnd.paw.user.private.v1+json";
    public static final String USER_PRIVATE_LIST_V1_JSON = "application/vnd.paw.user.private.list.v1+json";
    /** Name, email, phone and CBU, for whoever shares a reservation with the user. Same URN as {@link #USER_V1_JSON}. */
    public static final String USER_CONTACT_V1_JSON = "application/vnd.paw.user.contact.v1+json";
    /** {@code POST /users} body {@code {"email": …}} that asks for a password-reset code. */
    public static final String USER_PASSWORD_RESET_V1_JSON = "application/vnd.paw.user.password-reset.v1+json";
    /** {@code POST /users} body {@code {"email": …}} that asks for a new email-verification code. */
    public static final String USER_VERIFICATION_CODE_V1_JSON = "application/vnd.paw.user.verification-code.v1+json";
    public static final String CAR_SUMMARY_V1_JSON = "application/vnd.paw.car.summary.v1+json";
    public static final String CAR_SUMMARY_LIST_V1_JSON = "application/vnd.paw.car.summary.list.v1+json";
    public static final String CAR_V1_JSON = "application/vnd.paw.car.v1+json";
    /** The {@code car} part of {@code POST /cars}. */
    public static final String CAR_CREATE_V1_JSON = "application/vnd.paw.car.create.v1+json";
    /** Owner/admin detail (includes licence plate). Same URN as {@link #CAR_V1_JSON}. */
    public static final String CAR_PRIVATE_V1_JSON = "application/vnd.paw.car.private.v1+json";
    public static final String CAR_PRIVATE_LIST_V1_JSON = "application/vnd.paw.car.private.list.v1+json";
    /** Owner/admin earnings and reservation metrics for a single car. */
    public static final String CAR_EARNINGS_V1_JSON = "application/vnd.paw.car.earnings.v1+json";
    public static final String AVAILABILITY_V1_JSON = "application/vnd.paw.availability.v1+json";
    public static final String AVAILABILITY_LIST_V1_JSON = "application/vnd.paw.availability.list.v1+json";
    /**
     * A stored period with the street number of its pickup point, for the owner, admins and a rider who paid a
     * reservation priced with it.
     */
    public static final String AVAILABILITY_PRIVATE_V1_JSON = "application/vnd.paw.availability.private.v1+json";
    public static final String BRAND_V1_JSON = "application/vnd.paw.brand.v1+json";
    public static final String BRAND_LIST_V1_JSON = "application/vnd.paw.brand.list.v1+json";
    public static final String MODEL_V1_JSON = "application/vnd.paw.model.v1+json";
    public static final String MODEL_LIST_V1_JSON = "application/vnd.paw.model.list.v1+json";
    public static final String PRICE_MARKET_INSIGHT_V1_JSON = "application/vnd.paw.pricemarketinsight.v1+json";
    public static final String NEIGHBORHOOD_V1_JSON = "application/vnd.paw.neighborhood.v1+json";
    public static final String NEIGHBORHOOD_LIST_V1_JSON = "application/vnd.paw.neighborhood.list.v1+json";
    public static final String RESERVATION_SUMMARY_V1_JSON = "application/vnd.paw.reservation.summary.v1+json";
    public static final String RESERVATION_SUMMARY_LIST_V1_JSON = "application/vnd.paw.reservation.summary.list.v1+json";
    public static final String RESERVATION_V1_JSON = "application/vnd.paw.reservation.v1+json";
    /** The body that creates a reservation: the car and availability it books, by URN, and the dates. */
    public static final String RESERVATION_CREATE_V1_JSON = "application/vnd.paw.reservation.create.v1+json";
    public static final String MESSAGE_V1_JSON = "application/vnd.paw.message.v1+json";
    public static final String MESSAGE_LIST_V1_JSON = "application/vnd.paw.message.list.v1+json";
    public static final String REVIEW_V1_JSON = "application/vnd.paw.review.v1+json";
    public static final String REVIEW_LIST_V1_JSON = "application/vnd.paw.review.list.v1+json";
    public static final String PICTURE_V1_JSON = "application/vnd.paw.picture.v1+json";
    public static final String PICTURE_LIST_V1_JSON = "application/vnd.paw.picture.list.v1+json";
    public static final String BOOKABLE_SEGMENT_LIST_V1_JSON = "application/vnd.paw.bookablesegment.list.v1+json";
    public static final String ERROR_V1_JSON = "application/vnd.paw.error.v1+json";
    public static final String VALIDATION_ERROR_V1_JSON = "application/vnd.paw.validation-error.v1+json";

    private VndMediaType() {
    }
}
