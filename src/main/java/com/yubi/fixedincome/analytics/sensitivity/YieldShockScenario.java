package com.yubi.fixedincome.analytics.sensitivity;

import java.math.BigDecimal;

/**
 * Immutable valuation and Taylor-approximation comparison for a single yield shock scenario.
 */
public record YieldShockScenario(
        int shockBps,
        BigDecimal shockedYield,
        BigDecimal shockedDirtyPrice,
        BigDecimal shockedCleanPrice,
        BigDecimal actualPriceChange,
        BigDecimal actualPriceChangePct,
        BigDecimal taylorApproximatedChange,
        BigDecimal approximationError
) {
}
