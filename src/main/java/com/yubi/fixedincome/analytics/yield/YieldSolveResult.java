package com.yubi.fixedincome.analytics.yield;

import java.math.BigDecimal;

/**
 * Immutable output of the Yield-to-Maturity solver.
 */
public record YieldSolveResult(
        BigDecimal yieldToMaturity,
        int iterations,
        BigDecimal residualPriceError,
        String methodUsed,
        boolean converged
) {
}
