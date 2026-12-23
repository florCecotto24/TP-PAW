package ar.edu.itba.paw.webapp.form.common;

/** Bounds of the price filters of the lists. */
public final class PriceLimits {

    /** PostgreSQL fails on a numeric with an exponent out of its range, like {@code 1e999999}. */
    public static final int MAX_DIGITS = 30;

    private PriceLimits() {
    }
}
