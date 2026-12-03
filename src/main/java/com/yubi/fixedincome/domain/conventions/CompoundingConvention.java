package com.yubi.fixedincome.domain.conventions;

/**
 * Supported yield compounding conventions for discounting cash flows.
 */
public enum CompoundingConvention {
    /**
     * Street/periodic compounding matching the bond's coupon frequency
     * (or semiannual = 2 for zero-coupon bonds): DF = (1 + y / f)^(-t * f).
     */
    PERIODIC,

    /**
     * Effective annual compounding: DF = (1 + y)^(-t).
     */
    ANNUAL,

    /**
     * Continuous compounding: DF = exp(-y * t).
     */
    CONTINUOUS
}
