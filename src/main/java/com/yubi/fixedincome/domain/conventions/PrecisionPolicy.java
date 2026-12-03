package com.yubi.fixedincome.domain.conventions;

import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Centralized numerical precision and rounding policy for the fixed-income engine.
 * <p>
 * All intermediate discounting, fractional power, day-count, and solver calculations use
 * {@link MathContext#DECIMAL128} (34 significant digits, {@link RoundingMode#HALF_EVEN})
 * to eliminate cumulative rounding drift. Final monetary and analytic outputs are rounded
 * explicitly at the domain boundary using banker's rounding ({@link RoundingMode#HALF_EVEN}).
 */
public final class PrecisionPolicy {

    /**
     * High-precision context for all intermediate calculations (34 significant digits).
     */
    public static final MathContext INTERMEDIATE_MC = MathContext.DECIMAL128;

    /**
     * Default rounding mode: IEEE 754 banker's rounding (HALF_EVEN).
     */
    public static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_EVEN;

    /**
     * Scale for monetary prices and accrued interest (8 decimal places).
     */
    public static final int PRICE_SCALE = 8;

    /**
     * Scale for yields, rates, and day-count fractions (10 decimal places).
     */
    public static final int RATE_SCALE = 10;

    /**
     * Scale for duration, convexity, and elasticity metrics (8 decimal places).
     */
    public static final int ANALYTICS_SCALE = 8;

    private PrecisionPolicy() {
    }
}
