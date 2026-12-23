package ar.edu.itba.paw.models.dto.car;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.Optional;

/** Min / max / average day prices for active cars with the same brand and model. */
public final class CarPriceMarketInsight {

    /** Day price ≤ this fraction of peer average → {@link PriceMarketPosition#BELOW_MARKET}. */
    public static final BigDecimal BELOW_MARKET_THRESHOLD = new BigDecimal("0.90");
    /** Day price above this fraction of peer average → {@link PriceMarketPosition#ABOVE_MARKET}. */
    public static final BigDecimal ABOVE_MARKET_THRESHOLD = new BigDecimal("1.10");

    /** With fewer comparable cars, their average says nothing about the market. */
    public static final int MIN_COMPARABLE_CARS = 2;

    private final BigDecimal minPrice;
    private final BigDecimal maxPrice;
    private final BigDecimal averagePrice;
    private final long sampleCount;

    public CarPriceMarketInsight(
            final BigDecimal minPrice,
            final BigDecimal maxPrice,
            final BigDecimal averagePrice,
            final long sampleCount) {
        this.minPrice = scaleMoney(minPrice);
        this.maxPrice = scaleMoney(maxPrice);
        this.averagePrice = scaleMoney(averagePrice);
        this.sampleCount = sampleCount;
    }

    public BigDecimal getMinPrice() {
        return minPrice;
    }

    public BigDecimal getMaxPrice() {
        return maxPrice;
    }

    public BigDecimal getAveragePrice() {
        return averagePrice;
    }

    public long getSampleCount() {
        return sampleCount;
    }

    /**
     * Classifies {@code dayPrice} against {@link #getAveragePrice()} when at least {@link #MIN_COMPARABLE_CARS} exist.
     */
    public Optional<PriceMarketPosition> classifyDayPrice(final BigDecimal dayPrice) {
        if (dayPrice == null || averagePrice == null || sampleCount < MIN_COMPARABLE_CARS) {
            return Optional.empty();
        }
        final BigDecimal scaledDayPrice = dayPrice.setScale(2, RoundingMode.HALF_UP);
        // The average is in cents and the bounds are exact, as in the search filter by market position.
        final BigDecimal lowBound = averagePrice.multiply(BELOW_MARKET_THRESHOLD);
        final BigDecimal highBound = averagePrice.multiply(ABOVE_MARKET_THRESHOLD);
        if (scaledDayPrice.compareTo(lowBound) <= 0) {
            return Optional.of(PriceMarketPosition.BELOW_MARKET);
        }
        if (scaledDayPrice.compareTo(highBound) <= 0) {
            return Optional.of(PriceMarketPosition.AT_MARKET);
        }
        return Optional.of(PriceMarketPosition.ABOVE_MARKET);
    }

    private static BigDecimal scaleMoney(final BigDecimal value) {
        Objects.requireNonNull(value, "value");
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
