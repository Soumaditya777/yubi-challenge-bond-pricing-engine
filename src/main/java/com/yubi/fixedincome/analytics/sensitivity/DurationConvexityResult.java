package com.yubi.fixedincome.analytics.sensitivity;

import java.math.BigDecimal;

/**
 * Immutable duration, convexity, and DV01 risk metrics for a bond at a given yield.
 */
public record DurationConvexityResult(
        BigDecimal macaulayDuration,
        BigDecimal modifiedDuration,
        BigDecimal convexity,
        BigDecimal dv01,
        BigDecimal dirtyPrice,
        BigDecimal marketYield
) {
}
