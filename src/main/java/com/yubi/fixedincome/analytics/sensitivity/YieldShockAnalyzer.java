package com.yubi.fixedincome.analytics.sensitivity;

import com.yubi.fixedincome.domain.bond.Bond;
import com.yubi.fixedincome.domain.cashflow.CashFlowGenerator;
import com.yubi.fixedincome.domain.cashflow.CashFlowSchedule;
import com.yubi.fixedincome.domain.conventions.PrecisionPolicy;
import com.yubi.fixedincome.domain.pricing.BondPriceResult;
import com.yubi.fixedincome.domain.pricing.BondPricingEngine;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Evaluates bond price sensitivity across parallel yield shock scenarios (in basis points)
 * and compares exact full repricing against the second-order Duration-Convexity Taylor expansion.
 */
public final class YieldShockAnalyzer {

    public static final List<Integer> DEFAULT_SHOCKS_BPS = List.of(-100, -50, -25, -10, 10, 25, 50, 100);
    private static final BigDecimal BPS_DIVISOR = BigDecimal.valueOf(10_000);
    private static final BigDecimal HALF = new BigDecimal("0.5");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final CashFlowGenerator cashFlowGenerator;
    private final BondPricingEngine pricingEngine;
    private final DurationConvexityCalculator durationCalculator;

    public YieldShockAnalyzer() {
        this.cashFlowGenerator = new CashFlowGenerator();
        this.pricingEngine = new BondPricingEngine(cashFlowGenerator);
        this.durationCalculator = new DurationConvexityCalculator(cashFlowGenerator, pricingEngine);
    }

    public YieldShockAnalyzer(CashFlowGenerator cashFlowGenerator,
                              BondPricingEngine pricingEngine,
                              DurationConvexityCalculator durationCalculator) {
        this.cashFlowGenerator = Objects.requireNonNull(cashFlowGenerator);
        this.pricingEngine = Objects.requireNonNull(pricingEngine);
        this.durationCalculator = Objects.requireNonNull(durationCalculator);
    }

    public List<YieldShockScenario> analyze(Bond bond, BigDecimal baseYield, List<Integer> shocksBps) {
        Objects.requireNonNull(bond, "bond must not be null");
        Objects.requireNonNull(baseYield, "baseYield must not be null");
        List<Integer> effectiveShocks = (shocksBps == null || shocksBps.isEmpty())
                ? DEFAULT_SHOCKS_BPS
                : shocksBps;

        CashFlowSchedule schedule = cashFlowGenerator.generate(bond);
        BondPriceResult basePrice = pricingEngine.price(bond, baseYield, schedule);
        DurationConvexityResult risk = durationCalculator.calculate(bond, baseYield, schedule);

        BigDecimal p0 = basePrice.dirtyPrice();
        List<YieldShockScenario> scenarios = new ArrayList<>(effectiveShocks.size());

        for (int bps : effectiveShocks) {
            BigDecimal dy = BigDecimal.valueOf(bps).divide(BPS_DIVISOR, PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal shockedYield = baseYield.add(dy, PrecisionPolicy.INTERMEDIATE_MC);
            BondPriceResult shockedPrice = pricingEngine.price(bond, shockedYield, schedule);

            BigDecimal actualChange = shockedPrice.dirtyPrice().subtract(p0, PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal actualChangePct = p0.compareTo(BigDecimal.ZERO) == 0
                    ? BigDecimal.ZERO
                    : actualChange.divide(p0, PrecisionPolicy.INTERMEDIATE_MC)
                            .multiply(HUNDRED, PrecisionPolicy.INTERMEDIATE_MC);

            // Taylor 2nd-order: dP ≈ P0 * (-ModDur * dy + 0.5 * Convexity * dy^2)
            BigDecimal firstOrder = risk.modifiedDuration().negate().multiply(dy, PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal secondOrder = HALF.multiply(risk.convexity(), PrecisionPolicy.INTERMEDIATE_MC)
                    .multiply(dy.pow(2, PrecisionPolicy.INTERMEDIATE_MC), PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal taylorChange = p0.multiply(firstOrder.add(secondOrder, PrecisionPolicy.INTERMEDIATE_MC),
                    PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal approxError = actualChange.subtract(taylorChange, PrecisionPolicy.INTERMEDIATE_MC);

            scenarios.add(new YieldShockScenario(
                    bps,
                    shockedYield.setScale(PrecisionPolicy.RATE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                    shockedPrice.dirtyPrice(),
                    shockedPrice.cleanPrice(),
                    actualChange.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                    actualChangePct.setScale(PrecisionPolicy.ANALYTICS_SCALE, PrecisionPolicy.ROUNDING_MODE),
                    taylorChange.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                    approxError.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE)
            ));
        }

        return scenarios;
    }
}
