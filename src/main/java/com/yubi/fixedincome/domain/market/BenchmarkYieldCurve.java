package com.yubi.fixedincome.domain.market;

import com.yubi.fixedincome.domain.conventions.PrecisionPolicy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Immutable benchmark yield curve supporting deterministic piecewise-linear interpolation
 * in {@link BigDecimal} arithmetic.
 */
public final class BenchmarkYieldCurve {

    private final String curveId;
    private final String currency;
    private final List<YieldCurvePoint> points;

    public BenchmarkYieldCurve(String curveId, String currency, List<YieldCurvePoint> points) {
        if (curveId == null || curveId.isBlank()) {
            throw new MarketDataException("curveId must not be blank");
        }
        if (currency == null || !currency.matches("^[A-Z]{3}$")) {
            throw new MarketDataException("currency must be a 3-letter uppercase ISO code");
        }
        Objects.requireNonNull(points, "points must not be null");
        if (points.isEmpty()) {
            throw new MarketDataException("BenchmarkYieldCurve must contain at least one point");
        }

        List<YieldCurvePoint> sorted = new ArrayList<>(points);
        Collections.sort(sorted);
        for (int i = 1; i < sorted.size(); i++) {
            if (sorted.get(i).tenorYears().compareTo(sorted.get(i - 1).tenorYears()) == 0) {
                throw new MarketDataException("Duplicate tenor in yield curve: " + sorted.get(i).tenorYears());
            }
        }
        this.curveId = curveId;
        this.currency = currency;
        this.points = Collections.unmodifiableList(sorted);
    }

    public String getCurveId() {
        return curveId;
    }

    public String getCurrency() {
        return currency;
    }

    public List<YieldCurvePoint> getPoints() {
        return points;
    }

    /**
     * Interpolates yield at {@code tenorYears} using piecewise-linear interpolation
     * (flat extrapolation at curve boundaries).
     */
    public BigDecimal interpolateYield(BigDecimal tenorYears) {
        Objects.requireNonNull(tenorYears, "tenorYears must not be null");
        if (tenorYears.compareTo(BigDecimal.ZERO) <= 0) {
            throw new MarketDataException("tenorYears must be strictly positive");
        }
        if (points.size() == 1 || tenorYears.compareTo(points.get(0).tenorYears()) <= 0) {
            return points.get(0).yield();
        }
        YieldCurvePoint last = points.get(points.size() - 1);
        if (tenorYears.compareTo(last.tenorYears()) >= 0) {
            return last.yield();
        }

        for (int i = 0; i < points.size() - 1; i++) {
            YieldCurvePoint left = points.get(i);
            YieldCurvePoint right = points.get(i + 1);
            if (tenorYears.compareTo(left.tenorYears()) >= 0 && tenorYears.compareTo(right.tenorYears()) <= 0) {
                if (tenorYears.compareTo(left.tenorYears()) == 0) {
                    return left.yield();
                }
                BigDecimal dt = right.tenorYears().subtract(left.tenorYears(), PrecisionPolicy.INTERMEDIATE_MC);
                BigDecimal dy = right.yield().subtract(left.yield(), PrecisionPolicy.INTERMEDIATE_MC);
                BigDecimal frac = tenorYears.subtract(left.tenorYears(), PrecisionPolicy.INTERMEDIATE_MC)
                        .divide(dt, PrecisionPolicy.INTERMEDIATE_MC);
                return left.yield().add(dy.multiply(frac, PrecisionPolicy.INTERMEDIATE_MC),
                        PrecisionPolicy.INTERMEDIATE_MC);
            }
        }
        return last.yield();
    }
}
