package com.yubi.fixedincome.invariants;

import com.yubi.fixedincome.analytics.sensitivity.DurationConvexityCalculator;
import com.yubi.fixedincome.analytics.sensitivity.DurationConvexityResult;
import com.yubi.fixedincome.analytics.yield.YieldConvergenceException;
import com.yubi.fixedincome.analytics.yield.YieldSolveResult;
import com.yubi.fixedincome.analytics.yield.YieldToMaturitySolver;
import com.yubi.fixedincome.domain.bond.Bond;
import com.yubi.fixedincome.domain.bond.InvalidBondException;
import com.yubi.fixedincome.domain.cashflow.CashFlow;
import com.yubi.fixedincome.domain.cashflow.CashFlowGenerator;
import com.yubi.fixedincome.domain.cashflow.CashFlowSchedule;
import com.yubi.fixedincome.domain.conventions.CompoundingConvention;
import com.yubi.fixedincome.domain.conventions.CouponFrequency;
import com.yubi.fixedincome.domain.conventions.DayCountConvention;
import com.yubi.fixedincome.domain.conventions.PrecisionPolicy;
import com.yubi.fixedincome.domain.pricing.BondPriceResult;
import com.yubi.fixedincome.domain.pricing.BondPricingEngine;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Automated verification of the 12 core financial and systems invariants.
 */
class SystemInvariantsTest {

    private final CashFlowGenerator cashFlowGenerator = new CashFlowGenerator();
    private final BondPricingEngine pricingEngine = new BondPricingEngine(cashFlowGenerator);
    private final DurationConvexityCalculator durationCalculator = new DurationConvexityCalculator(cashFlowGenerator, pricingEngine);
    private final YieldToMaturitySolver yieldSolver = new YieldToMaturitySolver(cashFlowGenerator, pricingEngine, durationCalculator);

    private Bond sampleBond() {
        return Bond.builder()
                .bondId("INV-BOND-1")
                .faceValue(new BigDecimal("1000.00"))
                .couponRate(new BigDecimal("0.0725"))
                .issueDate(LocalDate.of(2024, 1, 15))
                .settlementDate(LocalDate.of(2024, 9, 10))
                .maturityDate(LocalDate.of(2034, 1, 15))
                .couponFrequency(CouponFrequency.SEMIANNUAL)
                .dayCountConvention(DayCountConvention.ACT_ACT_ICMA)
                .compoundingConvention(CompoundingConvention.PERIODIC)
                .currency("INR")
                .build();
    }

    @Test
    void invariant1_cleanPriceEqualsDirtyPriceMinusAccruedInterest() {
        Bond bond = sampleBond();
        for (String y : List.of("0.01", "0.055", "0.0725", "0.125")) {
            BondPriceResult res = pricingEngine.price(bond, new BigDecimal(y));
            assertThat(res.cleanPrice()).isEqualByComparingTo(res.dirtyPrice().subtract(res.accruedInterest()));
        }
    }

    @Test
    void invariant2_identicalInputsProduceIdenticalOutputs() {
        Bond bond = sampleBond();
        BigDecimal y = new BigDecimal("0.0685");
        BondPriceResult first = pricingEngine.price(bond, y);
        for (int i = 0; i < 20; i++) {
            BondPriceResult next = pricingEngine.price(bond, y);
            assertThat(next).isEqualTo(first);
        }
    }

    @Test
    void invariant3_4_5_cashFlowsOrderedUniqueAndPrincipalRepaidAtMaturity() {
        for (CouponFrequency freq : CouponFrequency.values()) {
            Bond bond = Bond.builder()
                    .faceValue(new BigDecimal("1000"))
                    .couponRate(freq.isZeroCoupon() ? BigDecimal.ZERO : new BigDecimal("0.06"))
                    .issueDate(LocalDate.of(2024, 1, 15))
                    .settlementDate(LocalDate.of(2024, 5, 10))
                    .maturityDate(LocalDate.of(2028, 1, 15))
                    .couponFrequency(freq)
                    .dayCountConvention(freq.isZeroCoupon() ? DayCountConvention.ACT_365_FIXED : DayCountConvention.ACT_ACT_ICMA)
                    .currency("USD")
                    .build();

            CashFlowSchedule schedule = cashFlowGenerator.generate(bond);
            List<CashFlow> flows = schedule.allCashFlows();
            assertThat(flows).isNotEmpty();

            Set<LocalDate> seenEndDates = new HashSet<>();
            for (int i = 0; i < flows.size(); i++) {
                CashFlow cf = flows.get(i);
                assertThat(cf.accrualEndDate()).isAfter(cf.accrualStartDate());
                assertThat(seenEndDates.add(cf.accrualEndDate())).isTrue();
                if (i > 0) {
                    assertThat(cf.accrualStartDate()).isEqualTo(flows.get(i - 1).accrualEndDate());
                    assertThat(cf.accrualEndDate()).isAfter(flows.get(i - 1).accrualEndDate());
                }
            }

            BigDecimal totalPrincipal = flows.stream()
                    .map(CashFlow::principalAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(totalPrincipal).isEqualByComparingTo("1000");
            assertThat(flows.get(flows.size() - 1).principalAmount()).isEqualByComparingTo("1000");
        }
    }

    @Test
    void invariant6_invalidBondTermsAreRejected() {
        assertThatThrownBy(() -> Bond.builder()
                .faceValue(BigDecimal.ZERO)
                .couponRate(new BigDecimal("0.05"))
                .issueDate(LocalDate.of(2024, 1, 1))
                .settlementDate(LocalDate.of(2024, 2, 1))
                .maturityDate(LocalDate.of(2028, 1, 1))
                .couponFrequency(CouponFrequency.ANNUAL)
                .dayCountConvention(DayCountConvention.ACT_365_FIXED)
                .currency("USD")
                .build()).isInstanceOf(InvalidBondException.class);

        assertThatThrownBy(() -> Bond.builder()
                .faceValue(new BigDecimal("1000"))
                .couponRate(new BigDecimal("0.05"))
                .issueDate(LocalDate.of(2024, 1, 1))
                .settlementDate(LocalDate.of(2029, 1, 1))
                .maturityDate(LocalDate.of(2028, 1, 1))
                .couponFrequency(CouponFrequency.ANNUAL)
                .dayCountConvention(DayCountConvention.ACT_365_FIXED)
                .currency("USD")
                .build()).isInstanceOf(InvalidBondException.class);
    }

    @Test
    void invariant7_priceDecreasesStrictlyAsYieldIncreasesForPositiveCashFlows() {
        Bond bond = sampleBond();
        BigDecimal prevPrice = null;
        for (int bps = 100; bps <= 1500; bps += 100) {
            BigDecimal y = BigDecimal.valueOf(bps).divide(BigDecimal.valueOf(10_000));
            BigDecimal dirty = pricingEngine.price(bond, y).dirtyPrice();
            if (prevPrice != null) {
                assertThat(dirty).isLessThan(prevPrice);
            }
            prevPrice = dirty;
        }
    }

    @Test
    void invariant8_9_yieldSolverConvergesAndRoundTripsAcrossRandomizedBonds() {
        Random rng = new Random(42L);
        CouponFrequency[] freqs = {CouponFrequency.ANNUAL, CouponFrequency.SEMIANNUAL,
                CouponFrequency.QUARTERLY, CouponFrequency.MONTHLY};
        DayCountConvention[] dccs = DayCountConvention.values();

        for (int trial = 0; trial < 25; trial++) {
            CouponFrequency freq = freqs[rng.nextInt(freqs.length)];
            DayCountConvention dcc = dccs[rng.nextInt(dccs.length)];
            int years = 2 + rng.nextInt(15);
            LocalDate issue = LocalDate.of(2024, 1, 15);
            LocalDate maturity = issue.plusYears(years);
            LocalDate settlement = issue.plusDays(1 + rng.nextInt(300));
            BigDecimal coupon = BigDecimal.valueOf(1 + rng.nextInt(12))
                    .divide(BigDecimal.valueOf(100));
            BigDecimal trueYield = BigDecimal.valueOf(100 + rng.nextInt(1400))
                    .divide(BigDecimal.valueOf(10_000));

            Bond bond = Bond.builder()
                    .faceValue(new BigDecimal("1000"))
                    .couponRate(coupon)
                    .issueDate(issue)
                    .settlementDate(settlement)
                    .maturityDate(maturity)
                    .couponFrequency(freq)
                    .dayCountConvention(dcc)
                    .currency("USD")
                    .build();

            BondPriceResult priced = pricingEngine.price(bond, trueYield);
            YieldSolveResult solved = yieldSolver.solveFromCleanPrice(bond, priced.cleanPrice());

            assertThat(solved.converged()).isTrue();
            assertThat(solved.yieldToMaturity().subtract(trueYield).abs())
                    .isLessThan(new BigDecimal("1E-7"));

            BondPriceResult repriced = pricingEngine.price(bond, solved.yieldToMaturity());
            assertThat(repriced.cleanPrice().subtract(priced.cleanPrice()).abs())
                    .isLessThan(new BigDecimal("1E-5"));
        }

        // Explicit failure on impossible budget (1 iteration on non-trivial bond)
        assertThatThrownBy(() -> yieldSolver.solveFromCleanPrice(
                sampleBond(), new BigDecimal("950"), new BigDecimal("1E-12"), 1, false))
                .isInstanceOf(YieldConvergenceException.class);
    }

    @Test
    void invariant10_roundingPolicyUsesHalfEvenAtDocumentedScales() {
        BondPriceResult res = pricingEngine.price(sampleBond(), new BigDecimal("0.0685"));
        assertThat(res.dirtyPrice().scale()).isEqualTo(PrecisionPolicy.PRICE_SCALE);
        assertThat(res.accruedInterest().scale()).isEqualTo(PrecisionPolicy.PRICE_SCALE);
        assertThat(res.cleanPrice().scale()).isEqualTo(PrecisionPolicy.PRICE_SCALE);
        assertThat(res.marketYield().scale()).isEqualTo(PrecisionPolicy.RATE_SCALE);
        assertThat(PrecisionPolicy.ROUNDING_MODE).isEqualTo(RoundingMode.HALF_EVEN);
    }

    @Test
    void invariant11_analyticalSensitivitiesAgreeWithCentralFiniteDifferences() {
        Bond bond = sampleBond();
        BigDecimal y = new BigDecimal("0.0685");
        BigDecimal h = new BigDecimal("0.0001"); // 1 bp

        DurationConvexityResult analytical = durationCalculator.calculate(bond, y);
        BigDecimal p0 = pricingEngine.price(bond, y).dirtyPrice();
        BigDecimal pUp = pricingEngine.price(bond, y.add(h)).dirtyPrice();
        BigDecimal pDown = pricingEngine.price(bond, y.subtract(h)).dirtyPrice();

        // Central diff Modified Duration: -(P(y+h) - P(y-h)) / (2 * h * P0)
        BigDecimal fdModDur = pDown.subtract(pUp)
                .divide(BigDecimal.valueOf(2).multiply(h).multiply(p0), PrecisionPolicy.INTERMEDIATE_MC);
        assertThat(analytical.modifiedDuration().subtract(fdModDur).abs())
                .isLessThan(new BigDecimal("1E-4"));

        // Central diff Convexity: (P(y+h) - 2*P0 + P(y-h)) / (h^2 * P0)
        BigDecimal fdConv = pUp.subtract(BigDecimal.valueOf(2).multiply(p0)).add(pDown)
                .divide(h.pow(2).multiply(p0), PrecisionPolicy.INTERMEDIATE_MC);
        assertThat(analytical.convexity().subtract(fdConv).abs())
                .isLessThan(new BigDecimal("1E-2"));
    }

    @Test
    void invariant12_concurrentRequestsCannotCorruptSharedState() throws Exception {
        Bond bond = sampleBond();
        BigDecimal y = new BigDecimal("0.0685");
        BondPriceResult expected = pricingEngine.price(bond, y);

        int threads = 8;
        int tasks = 200;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Callable<BondPriceResult>> callables = new ArrayList<>(tasks);
            for (int i = 0; i < tasks; i++) {
                callables.add(() -> pricingEngine.price(bond, y));
            }
            List<Future<BondPriceResult>> futures = pool.invokeAll(callables);
            for (Future<BondPriceResult> f : futures) {
                assertThat(f.get()).isEqualTo(expected);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
