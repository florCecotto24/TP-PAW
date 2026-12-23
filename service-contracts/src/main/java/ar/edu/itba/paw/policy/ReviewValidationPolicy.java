package ar.edu.itba.paw.policy;

/**
 * Limits of a review: the range of its rating, and the length of its comment, which comes from
 * {@code app.validation.review-comment-max-length}. Instances are created via
 * {@link #fromValidatedCommentMaxLength(int)}.
 */
public final class ReviewValidationPolicy {

    public static final int MIN_RATING = 1;
    public static final int MAX_RATING = 5;

    private final int commentMaxLength;

    public static ReviewValidationPolicy fromValidatedCommentMaxLength(final int commentMaxLength) {
        if (commentMaxLength < 1) {
            throw new IllegalArgumentException(
                    "app.validation.review-comment-max-length must be >= 1, got " + commentMaxLength);
        }
        return new ReviewValidationPolicy(commentMaxLength);
    }

    private ReviewValidationPolicy(final int commentMaxLength) {
        this.commentMaxLength = commentMaxLength;
    }

    public int getCommentMaxLength() {
        return commentMaxLength;
    }
}
