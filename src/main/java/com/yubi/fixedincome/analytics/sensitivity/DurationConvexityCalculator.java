package com.yubi.fixedincome.analytics.sensitivity;

import com.yubi.fixedincome.domain.bond.Bond;
import com.yubi.fixedincome.domain.cashflow.CashFlow;
import com.yubi.fixedincome.domain.cashflow.CashFlowGenerator;
import com.yubi.fixedincome.domain.cashflow.CashFlowSchedule;
import com.yubi.fixedincome.domain.conventions.CompoundingConvention;
import com.yubi.fixedincome.domain.conventions.PrecisionPolicy;
import com.yubi.fixedincome.domain.pricing.BondPricingEngine;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Analytical calculator for Macaulay duration, Modified duration, Convexity, and DV01.
 * <p>
 * All derivatives are computed analytically in {@link PrecisionPolicy#INTERMEDIATE_MC}
 * consistent with the bond's compounding convention.
 */
public final class DurationConvexityCalculator {

    private static final BigDecimal ONE_BASIS_POINT = new BigDecimal("0.0001");

    private final CashFlowGenerator cashFlowGenerator;
    private final BondPricingEngine pricingEngine;

    public DurationConvexityCalculator() {
        this(new CashFlowGenerator(), new BondPricingEngine());
    }

    public DurationConvexityCalculator(CashFlowGenerator cashFlowGenerator, BondPricingEngine pricingEngine) {
        this.cashFlowGenerator = Objects.requireNonNull(cashFlowGenerator, "cashFlowGenerator must not be null");
        this.pricingEngine = Objects.requireNonNull(pricingEngine, "pricingEngine must not be null");
    }

    public DurationConvexityResult calculate(Bond bond, BigDecimal marketYield) {
        CashFlowSchedule schedule = cashFlowGenerator.generate(bond);
        return calculate(bond, marketYield, schedule);
    }

    public DurationConvexityResult calculate(Bond bond, BigDecimal marketYield, CashFlowSchedule schedule) {
        Objects.requireNonNull(bond, "bond must not be null");
        Objects.requireNonNull(marketYield, "marketYield must not be null");
        Objects.requireNonNull(schedule, "schedule must not be null");

        List<CashFlow> futureFlows = schedule.futureCashFlows();
        BigDecimal dirtyPrice = BigDecimal.ZERO;
        BigDecimal weightedTime = BigDecimal.ZERO;
        BigDecimal weightedConvexity = BigDecimal.ZERO;

        CompoundingConvention compounding = bond.getCompoundingConvention();
        int freq = bond.getEffectiveCompoundingFrequency();
        BigDecimal freqDec = BigDecimal.valueOf(freq);
        BigDecimal invFreq = BigDecimal.ONE.divide(freqDec, PrecisionPolicy.INTERMEDIATE_MC);
        List<BigDecimal> discountFactors = pricingEngine.discountFactors(bond, marketYield, schedule);
        List<BigDecimal> times = pricingEngine.timesInYears(bond, schedule);

        for (int i = 0; i < futureFlows.size(); i++) {
            CashFlow cf = futureFlows.get(i);
            BigDecimal df = discountFactors.get(i);
            BigDecimal pv = cf.totalAmount().multiply(df, PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal t = times.get(i);

            dirtyPrice = dirtyPrice.add(pv, PrecisionPolicy.INTERMEDIATE_MC);
            weightedTime = weightedTime.add(t.multiply(pv, PrecisionPolicy.INTERMEDIATE_MC),
                    PrecisionPolicy.INTERMEDIATE_MC);

            BigDecimal convTerm;
            if (compounding == CompoundingConvention.PERIODIC) {
                convTerm = t.multiply(t.add(invFreq, PrecisionPolicy.INTERMEDIATE_MC), PrecisionPolicy.INTERMEDIATE_MC);
            } else if (compounding == CompoundingConvention.ANNUAL) {
                convTerm = t.multiply(t.add(BigDecimal.ONE, PrecisionPolicy.INTERMEDIATE_MC),
                        PrecisionPolicy.INTERMEDIATE_MC);
            } else {
                convTerm = t.multiply(t, PrecisionPolicy.INTERMEDIATE_MC);
            }
            weightedConvexity = weightedConvexity.add(
                    convTerm.multiply(pv, PrecisionPolicy.INTERMEDIATE_MC),
                    PrecisionPolicy.INTERMEDIATE_MC);
        }

        if (dirtyPrice.compareTo(BigDecimal.ZERO) == 0) {
            BigDecimal zero = BigDecimal.ZERO.setScale(PrecisionPolicy.ANALYTICS_SCALE, PrecisionPolicy.ROUNDING_MODE);
            return new DurationConvexityResult(zero, zero, zero, zero,
                    zero.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                    marketYield.setScale(PrecisionPolicy.RATE_SCALE, PrecisionPolicy.ROUNDING_MODE));
        }

        BigDecimal macaulay = weightedTime.divide(dirtyPrice, PrecisionPolicy.INTERMEDIATE_MC);
        BigDecimal discountBase = switch (compounding) {
            case PERIODIC -> BigDecimal.ONE.add(
                    marketYield.divide(freqDec, PrecisionPolicy.INTERMEDIATE_MC),
                    PrecisionPolicy.INTERMEDIATE_MC);
            case ANNUAL -> BigDecimal.ONE.add(marketYield, PrecisionPolicy.INTERMEDIATE_MC);
            case CONTINUOUS -> BigDecimal.ONE;
        };

        BigDecimal modified = macaulay.divide(discountBase, PrecisionPolicy.INTERMEDIATE_MC);
        BigDecimal convexity = weightedConvexity.divide(
                dirtyPrice.multiply(discountBase.pow(2, PrecisionPolicy.INTERMEDIATE_MC),
                        PrecisionPolicy.INTERMEDIATE_MC),
                PrecisionPolicy.INTERMEDIATE_MC);
        BigDecimal dv01 = dirtyPrice.multiply(modified, PrecisionPolicy.INTERMEDIATE_MC)
                .multiply(ONE_BASIS_POINT, PrecisionPolicy.INTERMEDIATE_MC);

        return new DurationConvexityResult(
                macaulay.setScale(PrecisionPolicy.ANALYTICS_SCALE, PrecisionPolicy.ROUNDING_MODE),
                modified.setScale(PrecisionPolicy.ANALYTICS_SCALE, PrecisionPolicy.ROUNDING_MODE),
                convexity.setScale(PrecisionPolicy.ANALYTICS_SCALE, PrecisionPolicy.ROUNDING_MODE),
                dv01.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                dirtyPrice.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                marketYield.setScale(PrecisionPolicy.RATE_SCALE, PrecisionPolicy.ROUNDING_MODE)
        );
    }

    /**
     * Computes exact analytical first derivative {@code d(DirtyPrice)/dy} for Newton-Raphson YTM solving.
     */
    public BigDecimal rawPriceDerivative(Bond bond, BigDecimal marketYield, CashFlowSchedule schedule) {
        List<CashFlow> futureFlows = schedule.futureCashFlows();
        BigDecimal weightedTime = BigDecimal.ZERO;
        List<BigDecimal> discountFactors = pricingEngine.discountFactors(bond, marketYield, schedule);
        List<BigDecimal> times = pricingEngine.timesInYears(bond, schedule);
        for (int i = 0; i < futureFlows.size(); i++) {
            CashFlow cf = futureFlows.get(i);
            BigDecimal df = discountFactors.get(i);
            BigDecimal pv = cf.totalAmount().multiply(df, PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal t = times.get(i);
            weightedTime = weightedTime.add(t.multiply(pv, PrecisionPolicy.INTERMEDIATE_MC),
                    PrecisionPolicy.INTERMEDIATE_MC);
        }

        BigDecimal discountBase = switch (bond.getCompoundingConvention()) {
            case PERIODIC -> BigDecimal.ONE.add(
                    marketYield.divide(BigDecimal.valueOf(bond.getEffectiveCompoundingFrequency()),
                            PrecisionPolicy.INTERMEDIATE_MC),
                    PrecisionPolicy.INTERMEDIATE_MC);
            case ANNUAL -> BigDecimal.ONE.add(marketYield, PrecisionPolicy.INTERMEDIATE_MC);
            case CONTINUOUS -> BigDecimal.ONE;
        };

        return weightedTime.divide(discountBase, PrecisionPolicy.INTERMEDIATE_MC).negate();
    }
}
