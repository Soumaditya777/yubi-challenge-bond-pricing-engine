package com.yubi.fixedincome.analytics.yield;

import com.yubi.fixedincome.analytics.sensitivity.DurationConvexityCalculator;
import com.yubi.fixedincome.domain.bond.Bond;
import com.yubi.fixedincome.domain.cashflow.CashFlowGenerator;
import com.yubi.fixedincome.domain.cashflow.CashFlowSchedule;
import com.yubi.fixedincome.domain.conventions.CompoundingConvention;
import com.yubi.fixedincome.domain.conventions.PrecisionPolicy;
import com.yubi.fixedincome.domain.pricing.BondPricingEngine;
import com.yubi.fixedincome.domain.pricing.InvalidYieldException;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Numerical Yield-to-Maturity (YTM) solver using safeguarded Newton-Raphson
 * with a Bisection correctness baseline.
 * <p>
 * Never returns a fabricated yield: if the target price is non-positive,
 * unbracketable within feasible yield bounds, or fails to converge within
 * {@code maxIterations}, {@link YieldConvergenceException} is thrown.
 */
public final class YieldToMaturitySolver {

    public static final BigDecimal DEFAULT_TOLERANCE = new BigDecimal("1E-10");
    public static final int DEFAULT_MAX_ITERATIONS = 200;

    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal MAX_UPPER_YIELD = new BigDecimal("50.0");

    private final CashFlowGenerator cashFlowGenerator;
    private final BondPricingEngine pricingEngine;
    private final DurationConvexityCalculator durationCalculator;

    public YieldToMaturitySolver() {
        this.cashFlowGenerator = new CashFlowGenerator();
        this.pricingEngine = new BondPricingEngine(cashFlowGenerator);
        this.durationCalculator = new DurationConvexityCalculator(cashFlowGenerator, pricingEngine);
    }

    public YieldToMaturitySolver(CashFlowGenerator cashFlowGenerator,
                                 BondPricingEngine pricingEngine,
                                 DurationConvexityCalculator durationCalculator) {
        this.cashFlowGenerator = Objects.requireNonNull(cashFlowGenerator);
        this.pricingEngine = Objects.requireNonNull(pricingEngine);
        this.durationCalculator = Objects.requireNonNull(durationCalculator);
    }

    public YieldSolveResult solveFromCleanPrice(Bond bond, BigDecimal targetCleanPrice) {
        return solveFromCleanPrice(bond, targetCleanPrice, DEFAULT_TOLERANCE, DEFAULT_MAX_ITERATIONS, true);
    }

    public YieldSolveResult solveFromCleanPrice(Bond bond, BigDecimal targetCleanPrice,
                                                BigDecimal tolerance, int maxIterations,
                                                boolean useSafeguardedNewton) {
        Objects.requireNonNull(bond, "bond must not be null");
        Objects.requireNonNull(targetCleanPrice, "targetCleanPrice must not be null");
        CashFlowSchedule schedule = cashFlowGenerator.generate(bond);
        BigDecimal accrued = pricingEngine.calculateAccruedInterestRaw(bond, schedule);
        BigDecimal targetDirty = targetCleanPrice.add(accrued, PrecisionPolicy.INTERMEDIATE_MC);
        return solveFromDirtyPrice(bond, targetDirty, schedule, tolerance, maxIterations, useSafeguardedNewton);
    }

    public YieldSolveResult solveFromDirtyPrice(Bond bond, BigDecimal targetDirtyPrice) {
        return solveFromDirtyPrice(bond, targetDirtyPrice, DEFAULT_TOLERANCE, DEFAULT_MAX_ITERATIONS, true);
    }

    public YieldSolveResult solveFromDirtyPrice(Bond bond, BigDecimal targetDirtyPrice,
                                                BigDecimal tolerance, int maxIterations,
                                                boolean useSafeguardedNewton) {
        Objects.requireNonNull(bond, "bond must not be null");
        CashFlowSchedule schedule = cashFlowGenerator.generate(bond);
        return solveFromDirtyPrice(bond, targetDirtyPrice, schedule, tolerance, maxIterations, useSafeguardedNewton);
    }

    public YieldSolveResult solveFromDirtyPrice(Bond bond, BigDecimal targetDirtyPrice,
                                                CashFlowSchedule schedule,
                                                BigDecimal tolerance, int maxIterations,
                                                boolean useSafeguardedNewton) {
        Objects.requireNonNull(targetDirtyPrice, "targetDirtyPrice must not be null");
        Objects.requireNonNull(tolerance, "tolerance must not be null");
        if (tolerance.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("tolerance must be strictly positive");
        }
        if (maxIterations <= 0) {
            throw new IllegalArgumentException("maxIterations must be strictly positive");
        }
        if (targetDirtyPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidYieldException("Target dirty price must be strictly positive; got " + targetDirtyPrice);
        }
        if (schedule.futureCashFlows().isEmpty()) {
            throw new YieldConvergenceException("Cannot solve YTM for bond with no future cash flows");
        }

        BigDecimal low = minYieldBound(bond);
        BigDecimal high = new BigDecimal("5.0");

        BigDecimal fLow = residual(bond, low, targetDirtyPrice, schedule);
        if (fLow.compareTo(BigDecimal.ZERO) < 0) {
            throw new YieldConvergenceException(
                    "Target dirty price " + targetDirtyPrice + " exceeds maximum bracket price at y=" + low);
        }

        BigDecimal fHigh = residual(bond, high, targetDirtyPrice, schedule);
        while (fHigh.compareTo(BigDecimal.ZERO) > 0 && high.compareTo(MAX_UPPER_YIELD) < 0) {
            high = high.multiply(TWO, PrecisionPolicy.INTERMEDIATE_MC);
            if (high.compareTo(MAX_UPPER_YIELD) > 0) {
                high = MAX_UPPER_YIELD;
            }
            fHigh = residual(bond, high, targetDirtyPrice, schedule);
        }
        if (fHigh.compareTo(BigDecimal.ZERO) > 0) {
            throw new YieldConvergenceException(
                    "Target dirty price " + targetDirtyPrice + " is below minimum bracket price at y=" + high);
        }

        BigDecimal y = bond.getCouponRate().max(low).min(high);
        if (y.compareTo(low) <= 0 || y.compareTo(high) >= 0) {
            y = low.add(high, PrecisionPolicy.INTERMEDIATE_MC).divide(TWO, PrecisionPolicy.INTERMEDIATE_MC);
        }

        BigDecimal fy = residual(bond, y, targetDirtyPrice, schedule);
        String method = useSafeguardedNewton ? "SAFEGUARDED_NEWTON" : "BISECTION";

        for (int iter = 1; iter <= maxIterations; iter++) {
            if (fy.abs().compareTo(tolerance) <= 0) {
                return new YieldSolveResult(
                        y.setScale(PrecisionPolicy.RATE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                        iter - 1,
                        fy.abs().setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                        method,
                        true
                );
            }

            if (fy.compareTo(BigDecimal.ZERO) > 0) {
                low = y;
            } else {
                high = y;
            }

            if (high.subtract(low, PrecisionPolicy.INTERMEDIATE_MC).compareTo(tolerance) <= 0) {
                BigDecimal mid = low.add(high, PrecisionPolicy.INTERMEDIATE_MC)
                        .divide(TWO, PrecisionPolicy.INTERMEDIATE_MC);
                BigDecimal fMid = residual(bond, mid, targetDirtyPrice, schedule);
                return new YieldSolveResult(
                        mid.setScale(PrecisionPolicy.RATE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                        iter,
                        fMid.abs().setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                        method,
                        true
                );
            }

            BigDecimal nextY = null;
            if (useSafeguardedNewton) {
                BigDecimal dfdy = durationCalculator.rawPriceDerivative(bond, y, schedule);
                if (dfdy.abs().compareTo(new BigDecimal("1E-18")) > 0) {
                    BigDecimal candidate = y.subtract(
                            fy.divide(dfdy, PrecisionPolicy.INTERMEDIATE_MC),
                            PrecisionPolicy.INTERMEDIATE_MC);
                    if (candidate.compareTo(low) > 0 && candidate.compareTo(high) < 0) {
                        nextY = candidate;
                    }
                }
            }

            if (nextY == null) {
                nextY = low.add(high, PrecisionPolicy.INTERMEDIATE_MC)
                        .divide(TWO, PrecisionPolicy.INTERMEDIATE_MC);
            }

            y = nextY;
            fy = residual(bond, y, targetDirtyPrice, schedule);
        }

        throw new YieldConvergenceException(
                "YTM solver failed to converge within " + maxIterations + " iterations (residual=" + fy.abs() + ")");
    }

    private BigDecimal residual(Bond bond, BigDecimal yield, BigDecimal targetDirtyPrice, CashFlowSchedule schedule) {
        BigDecimal modelDirty = pricingEngine.calculateRawDirtyPrice(bond, yield, schedule);
        return modelDirty.subtract(targetDirtyPrice, PrecisionPolicy.INTERMEDIATE_MC);
    }

    private BigDecimal minYieldBound(Bond bond) {
        if (bond.getCompoundingConvention() == CompoundingConvention.PERIODIC) {
            int freq = bond.getEffectiveCompoundingFrequency();
            return new BigDecimal("-0.95").multiply(BigDecimal.valueOf(freq), PrecisionPolicy.INTERMEDIATE_MC);
        } else if (bond.getCompoundingConvention() == CompoundingConvention.ANNUAL) {
            return new BigDecimal("-0.95");
        } else {
            return new BigDecimal("-2.0");
        }
    }
}
