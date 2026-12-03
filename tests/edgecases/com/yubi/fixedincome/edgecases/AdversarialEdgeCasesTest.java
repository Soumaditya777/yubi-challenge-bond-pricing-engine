package com.yubi.fixedincome.edgecases;

import com.yubi.fixedincome.analytics.yield.YieldConvergenceException;
import com.yubi.fixedincome.analytics.yield.YieldSolveResult;
import com.yubi.fixedincome.analytics.yield.YieldToMaturitySolver;
import com.yubi.fixedincome.domain.bond.Bond;
import com.yubi.fixedincome.domain.bond.InvalidBondException;
import com.yubi.fixedincome.domain.cashflow.CashFlowGenerator;
import com.yubi.fixedincome.domain.cashflow.CashFlowSchedule;
import com.yubi.fixedincome.domain.conventions.CompoundingConvention;
import com.yubi.fixedincome.domain.conventions.CouponFrequency;
import com.yubi.fixedincome.domain.conventions.DayCountConvention;
import com.yubi.fixedincome.domain.market.MarketDataException;
import com.yubi.fixedincome.domain.market.MarketDataOrigin;
import com.yubi.fixedincome.domain.market.MarketDataSnapshot;
import com.yubi.fixedincome.domain.market.StaleMarketDataException;
import com.yubi.fixedincome.domain.pricing.BondPriceResult;
import com.yubi.fixedincome.domain.pricing.BondPricingEngine;
import com.yubi.fixedincome.domain.pricing.InvalidYieldException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdversarialEdgeCasesTest {

    private final CashFlowGenerator generator = new CashFlowGenerator();
    private final BondPricingEngine engine = new BondPricingEngine(generator);
    private final YieldToMaturitySolver solver = new YieldToMaturitySolver();

    @Test
    void leapYearAndFebruaryEndOfMonthSchedulePreservesMonthEndDates() {
        Bond bond = Bond.builder()
                .faceValue(new BigDecimal("1000"))
                .couponRate(new BigDecimal("0.05"))
                .issueDate(LocalDate.of(2024, 2, 29))
                .settlementDate(LocalDate.of(2024, 5, 15))
                .maturityDate(LocalDate.of(2028, 2, 29))
                .couponFrequency(CouponFrequency.SEMIANNUAL)
                .dayCountConvention(DayCountConvention.ACT_ACT_ICMA)
                .endOfMonth(true)
                .currency("USD")
                .build();

        CashFlowSchedule schedule = generator.generate(bond);
        assertThat(schedule.allCashFlows()).hasSize(8);
        assertThat(schedule.allCashFlows().get(0).accrualEndDate()).isEqualTo(LocalDate.of(2024, 8, 31));
        assertThat(schedule.allCashFlows().get(1).accrualEndDate()).isEqualTo(LocalDate.of(2025, 2, 28));
        assertThat(schedule.allCashFlows().get(7).accrualEndDate()).isEqualTo(LocalDate.of(2028, 2, 29));
    }

    @Test
    void extremeYieldsLargeFaceValueAndTinyCouponRemainAccurate() {
        Bond largeFaceTinyCoupon = Bond.builder()
                .faceValue(new BigDecimal("1000000000000")) // 1 trillion
                .couponRate(new BigDecimal("0.000001"))      // 0.01 bps
                .issueDate(LocalDate.of(2024, 1, 1))
                .settlementDate(LocalDate.of(2024, 6, 1))
                .maturityDate(LocalDate.of(2034, 1, 1))
                .couponFrequency(CouponFrequency.ANNUAL)
                .dayCountConvention(DayCountConvention.ACT_365_FIXED)
                .compoundingConvention(CompoundingConvention.ANNUAL)
                .currency("USD")
                .build();

        BondPriceResult lowYield = engine.price(largeFaceTinyCoupon, new BigDecimal("-0.05"));
        assertThat(lowYield.dirtyPrice()).isGreaterThan(largeFaceTinyCoupon.getFaceValue());

        BondPriceResult highYield = engine.price(largeFaceTinyCoupon, new BigDecimal("2.00"));
        assertThat(highYield.dirtyPrice()).isPositive();
        assertThat(highYield.dirtyPrice()).isLessThan(largeFaceTinyCoupon.getFaceValue());
    }

    @Test
    void invalidYieldsAndNegativePricesAreRejected() {
        Bond bond = Bond.builder()
                .faceValue(new BigDecimal("1000"))
                .couponRate(new BigDecimal("0.05"))
                .issueDate(LocalDate.of(2024, 1, 1))
                .settlementDate(LocalDate.of(2024, 6, 1))
                .maturityDate(LocalDate.of(2029, 1, 1))
                .couponFrequency(CouponFrequency.SEMIANNUAL)
                .dayCountConvention(DayCountConvention.ACT_365_FIXED)
                .compoundingConvention(CompoundingConvention.PERIODIC)
                .currency("USD")
                .build();

        // 1 + y/2 <= 0 when y <= -2.0
        assertThatThrownBy(() -> engine.price(bond, new BigDecimal("-2.0")))
                .isInstanceOf(InvalidYieldException.class);

        // Zero-coupon non-zero coupon rate rejected
        assertThatThrownBy(() -> Bond.builder()
                .faceValue(new BigDecimal("1000"))
                .couponRate(new BigDecimal("0.05"))
                .issueDate(LocalDate.of(2024, 1, 1))
                .settlementDate(LocalDate.of(2024, 6, 1))
                .maturityDate(LocalDate.of(2029, 1, 1))
                .couponFrequency(CouponFrequency.ZERO_COUPON)
                .dayCountConvention(DayCountConvention.ACT_365_FIXED)
                .currency("USD")
                .build()).isInstanceOf(InvalidBondException.class);

        // Unbracketable price (e.g. negative target price)
        assertThatThrownBy(() -> solver.solveFromDirtyPrice(bond, new BigDecimal("-10")))
                .isInstanceOf(InvalidYieldException.class);

        // Extremely high target price above max bracket at y=-1.90
        assertThatThrownBy(() -> solver.solveFromDirtyPrice(bond, new BigDecimal("1E20")))
                .isInstanceOf(YieldConvergenceException.class);
    }

    @Test
    void bisectionBaselineAndNewtonMatchOnZeroCouponBond() {
        Bond zero = Bond.builder()
                .faceValue(new BigDecimal("1000"))
                .couponRate(BigDecimal.ZERO)
                .issueDate(LocalDate.of(2024, 1, 1))
                .settlementDate(LocalDate.of(2024, 7, 1))
                .maturityDate(LocalDate.of(2028, 1, 1))
                .couponFrequency(CouponFrequency.ZERO_COUPON)
                .dayCountConvention(DayCountConvention.ACT_365_FIXED)
                .currency("INR")
                .build();

        YieldSolveResult bisection = solver.solveFromCleanPrice(
                zero, new BigDecimal("799.20"), YieldToMaturitySolver.DEFAULT_TOLERANCE, 200, false);
        YieldSolveResult newton = solver.solveFromCleanPrice(
                zero, new BigDecimal("799.20"), YieldToMaturitySolver.DEFAULT_TOLERANCE, 200, true);

        assertThat(bisection.converged()).isTrue();
        assertThat(newton.converged()).isTrue();
        assertThat(newton.iterations()).isLessThan(bisection.iterations());
        assertThat(newton.yieldToMaturity().subtract(bisection.yieldToMaturity()).abs())
                .isLessThan(new BigDecimal("1E-8"));
    }

    @Test
    void staleAndMissingMarketDataAreRejectedExplicitly() {
        Instant oldTime = Instant.parse("2026-01-01T00:00:00Z");
        Instant now = Instant.parse("2026-01-01T02:00:00Z");
        MarketDataSnapshot snapshot = new MarketDataSnapshot(
                "SNAP-1", 1L, "BLOOMBERG-SIM", MarketDataOrigin.SIMULATED,
                oldTime, Map.of("BOND-A", new BigDecimal("0.06")), null);

        assertThatThrownBy(() -> snapshot.verifyFreshness(now, Duration.ofMinutes(30)))
                .isInstanceOf(StaleMarketDataException.class);

        assertThatThrownBy(() -> snapshot.requireInstrumentYield("MISSING-BOND"))
                .isInstanceOf(MarketDataException.class);
    }
}
