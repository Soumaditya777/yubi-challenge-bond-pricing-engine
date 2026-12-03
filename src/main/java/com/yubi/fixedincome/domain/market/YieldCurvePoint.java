package com.yubi.fixedincome.domain.market;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * A single tenor-yield point on a benchmark yield curve.
 */
public record YieldCurvePoint(BigDecimal tenorYears, BigDecimal yield) implements Comparable<YieldCurvePoint> {

    public YieldCurvePoint {
        Objects.requireNonNull(tenorYears, "tenorYears must not be null");
        Objects.requireNonNull(yield, "yield must not be null");
        if (tenorYears.compareTo(BigDecimal.ZERO) <= 0) {
            throw new MarketDataException("tenorYears must be strictly positive");
        }
    }

    @Override
    public int compareTo(YieldCurvePoint other) {
        return this.tenorYears.compareTo(other.tenorYears);
    }
}
