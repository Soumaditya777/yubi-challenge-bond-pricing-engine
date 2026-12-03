package com.yubi.fixedincome.domain.pricing;

import com.yubi.fixedincome.domain.bond.Bond;
import com.yubi.fixedincome.domain.cashflow.CashFlow;
import com.yubi.fixedincome.domain.cashflow.CashFlowGenerator;
import com.yubi.fixedincome.domain.cashflow.CashFlowSchedule;
import com.yubi.fixedincome.domain.conventions.BigDecimalMath;
import com.yubi.fixedincome.domain.conventions.CompoundingConvention;
import com.yubi.fixedincome.domain.conventions.DayCountConvention;
import com.yubi.fixedincome.domain.conventions.PrecisionPolicy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

/**
 * Deterministic, thread-safe discounted cash-flow bond pricing engine.
 * <p>
 * Computes dirty price, accrued interest, and clean price using pure {@link BigDecimal}
 * arithmetic under {@link PrecisionPolicy#INTERMEDIATE_MC} and guarantees
 * {@code Clean Price = Dirty Price - Accrued Interest} at {@link PrecisionPolicy#PRICE_SCALE}.
 */
public final class BondPricingEngine {

    private final CashFlowGenerator cashFlowGenerator;

    public BondPricingEngine() {
        this(new CashFlowGenerator());
    }

    public BondPricingEngine(CashFlowGenerator cashFlowGenerator) {
        this.cashFlowGenerator = Objects.requireNonNull(cashFlowGenerator, "cashFlowGenerator must not be null");
    }

    public BondPriceResult price(Bond bond, BigDecimal marketYield) {
        Objects.requireNonNull(bond, "bond must not be null");
        CashFlowSchedule schedule = cashFlowGenerator.generate(bond);
        return price(bond, marketYield, schedule);
    }

    public BondPriceResult price(Bond bond, BigDecimal marketYield, CashFlowSchedule schedule) {
        Objects.requireNonNull(bond, "bond must not be null");
        Objects.requireNonNull(marketYield, "marketYield must not be null");
        Objects.requireNonNull(schedule, "schedule must not be null");

        validateYield(bond, marketYield);

        List<CashFlow> futureFlows = schedule.futureCashFlows();
        if (futureFlows.isEmpty()) {
            BigDecimal zero = BigDecimal.ZERO.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE);
            return new BondPriceResult(zero, zero, zero, zero, zero,
                    marketYield.setScale(PrecisionPolicy.RATE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                    bond.getCurrency(), 0);
        }

        BigDecimal pvCoupons = BigDecimal.ZERO;
        BigDecimal pvPrincipal = BigDecimal.ZERO;

        for (int i = 0; i < futureFlows.size(); i++) {
            CashFlow cf = futureFlows.get(i);
            BigDecimal df = discountFactor(bond, marketYield, cf, i, schedule);
            if (cf.couponAmount().compareTo(BigDecimal.ZERO) != 0) {
                pvCoupons = pvCoupons.add(cf.couponAmount().multiply(df, PrecisionPolicy.INTERMEDIATE_MC),
                        PrecisionPolicy.INTERMEDIATE_MC);
            }
            if (cf.principalAmount().compareTo(BigDecimal.ZERO) != 0) {
                pvPrincipal = pvPrincipal.add(cf.principalAmount().multiply(df, PrecisionPolicy.INTERMEDIATE_MC),
                        PrecisionPolicy.INTERMEDIATE_MC);
            }
        }

        BigDecimal rawDirty = pvCoupons.add(pvPrincipal, PrecisionPolicy.INTERMEDIATE_MC);
        BigDecimal accrued = calculateAccruedInterestRaw(bond, schedule)
                .setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE);
        BigDecimal dirty = rawDirty.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE);
        BigDecimal clean = dirty.subtract(accrued);

        return new BondPriceResult(
                dirty,
                accrued,
                clean,
                pvCoupons.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                pvPrincipal.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                marketYield.setScale(PrecisionPolicy.RATE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                bond.getCurrency(),
                futureFlows.size()
        );
    }

    /**
     * Computes raw (unrounded) dirty price for high-precision numerical solvers and derivatives.
     */
    public BigDecimal calculateRawDirtyPrice(Bond bond, BigDecimal marketYield, CashFlowSchedule schedule) {
        validateYield(bond, marketYield);
        List<CashFlow> futureFlows = schedule.futureCashFlows();
        BigDecimal rawDirty = BigDecimal.ZERO;
        for (int i = 0; i < futureFlows.size(); i++) {
            CashFlow cf = futureFlows.get(i);
            BigDecimal df = discountFactor(bond, marketYield, cf, i, schedule);
            rawDirty = rawDirty.add(cf.totalAmount().multiply(df, PrecisionPolicy.INTERMEDIATE_MC),
                    PrecisionPolicy.INTERMEDIATE_MC);
        }
        return rawDirty;
    }

    public BigDecimal calculateAccruedInterest(Bond bond, CashFlowSchedule schedule) {
        return calculateAccruedInterestRaw(bond, schedule)
                .setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE);
    }

    public BigDecimal calculateAccruedInterestRaw(Bond bond, CashFlowSchedule schedule) {
        if (bond.getCouponFrequency().isZeroCoupon()) {
            return BigDecimal.ZERO;
        }
        return schedule.getCurrentAccrualPeriod()
                .map(current -> {
                    LocalDate settlement = schedule.settlementDate();
                    if (settlement.equals(current.accrualStartDate())) {
                        return BigDecimal.ZERO;
                    }
                    DayCountConvention dcc = bond.getDayCountConvention();
                    int freq = bond.getCouponFrequency().getPeriodsPerYear();

                    if (dcc == DayCountConvention.ACT_ACT_ICMA) {
                        BigDecimal accruedDcf = dcc.yearFraction(
                                current.accrualStartDate(), settlement,
                                current.refPeriodStartDate(), current.refPeriodEndDate(), freq);
                        BigDecimal periodDcf = current.dayCountFraction();
                        if (periodDcf.compareTo(BigDecimal.ZERO) == 0) {
                            return BigDecimal.ZERO;
                        }
                        BigDecimal ratio = accruedDcf.divide(periodDcf, PrecisionPolicy.INTERMEDIATE_MC);
                        return current.couponAmount().multiply(ratio, PrecisionPolicy.INTERMEDIATE_MC);
                    }

                    BigDecimal accruedDcf = dcc.yearFraction(
                            current.accrualStartDate(), settlement,
                            current.refPeriodStartDate(), current.refPeriodEndDate(), freq);
                    // Derive outstanding principal for this period from coupon / (rate * periodDcf)
                    // or use faceValue for bullet bonds
                    BigDecimal couponDcf = current.dayCountFraction();
                    if (couponDcf.compareTo(BigDecimal.ZERO) == 0) {
                        return BigDecimal.ZERO;
                    }
                    return current.couponAmount()
                            .multiply(accruedDcf, PrecisionPolicy.INTERMEDIATE_MC)
                            .divide(couponDcf, PrecisionPolicy.INTERMEDIATE_MC);
                })
                .orElse(BigDecimal.ZERO);
    }

    /**
     * Computes the time in years from settlement to a future cash flow, consistent with
     * the bond's day-count and compounding conventions.
     */
    public BigDecimal timeInYears(Bond bond, CashFlow cf, int futureIndex, CashFlowSchedule schedule) {
        LocalDate settlement = schedule.settlementDate();
        if (bond.getCompoundingConvention() == CompoundingConvention.PERIODIC) {
            int freq = bond.getEffectiveCompoundingFrequency();
            BigDecimal periodExp = periodicExponent(bond, cf, futureIndex, schedule);
            return periodExp.divide(BigDecimal.valueOf(freq), PrecisionPolicy.INTERMEDIATE_MC);
        }

        DayCountConvention dcc = bond.getDayCountConvention();
        if (dcc == DayCountConvention.ACT_ACT_ICMA) {
            // Sum fractional remaining current period + full subsequent periods in years
            if (bond.getCouponFrequency().isZeroCoupon()) {
                return DayCountConvention.ACT_365_FIXED.yearFraction(settlement, cf.accrualEndDate());
            }
            int freq = bond.getCouponFrequency().getPeriodsPerYear();
            BigDecimal periodExp = periodicExponent(bond, cf, futureIndex, schedule);
            return periodExp.divide(BigDecimal.valueOf(freq), PrecisionPolicy.INTERMEDIATE_MC);
        }
        return dcc.yearFraction(settlement, cf.accrualEndDate());
    }

    /**
     * Computes the discount factor DF(t) for a future cash flow at index {@code futureIndex}.
     */
    public BigDecimal discountFactor(Bond bond, BigDecimal marketYield, CashFlow cf,
                                     int futureIndex, CashFlowSchedule schedule) {
        CompoundingConvention compounding = bond.getCompoundingConvention();
        if (compounding == CompoundingConvention.PERIODIC) {
            int freq = bond.getEffectiveCompoundingFrequency();
            BigDecimal periodRate = marketYield.divide(BigDecimal.valueOf(freq), PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal base = BigDecimal.ONE.add(periodRate, PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal exponent = periodicExponent(bond, cf, futureIndex, schedule).negate();
            return BigDecimalMath.pow(base, exponent, PrecisionPolicy.INTERMEDIATE_MC);
        } else if (compounding == CompoundingConvention.ANNUAL) {
            BigDecimal base = BigDecimal.ONE.add(marketYield, PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal t = timeInYears(bond, cf, futureIndex, schedule).negate();
            return BigDecimalMath.pow(base, t, PrecisionPolicy.INTERMEDIATE_MC);
        } else {
            // CONTINUOUS: exp(-y * t)
            BigDecimal t = timeInYears(bond, cf, futureIndex, schedule);
            BigDecimal arg = marketYield.multiply(t, PrecisionPolicy.INTERMEDIATE_MC).negate();
            return BigDecimalMath.exp(arg, PrecisionPolicy.INTERMEDIATE_MC);
        }
    }

    private BigDecimal periodicExponent(Bond bond, CashFlow cf, int futureIndex, CashFlowSchedule schedule) {
        LocalDate settlement = schedule.settlementDate();
        if (bond.getCouponFrequency().isZeroCoupon()) {
            DayCountConvention dcc = bond.getDayCountConvention() == DayCountConvention.ACT_ACT_ICMA
                    ? DayCountConvention.ACT_365_FIXED
                    : bond.getDayCountConvention();
            BigDecimal years = dcc.yearFraction(settlement, cf.accrualEndDate());
            return years.multiply(BigDecimal.valueOf(bond.getEffectiveCompoundingFrequency()),
                    PrecisionPolicy.INTERMEDIATE_MC);
        }

        List<CashFlow> futureFlows = schedule.futureCashFlows();
        CashFlow firstFuture = futureFlows.get(0);
        int freq = bond.getCouponFrequency().getPeriodsPerYear();

        BigDecimal w;
        if (settlement.equals(firstFuture.accrualStartDate())) {
            w = BigDecimal.ONE;
        } else if (bond.getDayCountConvention() == DayCountConvention.ACT_ACT_ICMA) {
            long remainingDays = ChronoUnit.DAYS.between(settlement, firstFuture.accrualEndDate());
            long periodDays = ChronoUnit.DAYS.between(firstFuture.accrualStartDate(), firstFuture.accrualEndDate());
            w = periodDays == 0
                    ? BigDecimal.ONE
                    : BigDecimal.valueOf(remainingDays)
                            .divide(BigDecimal.valueOf(periodDays), PrecisionPolicy.INTERMEDIATE_MC);
        } else {
            BigDecimal remDcf = bond.getDayCountConvention().yearFraction(
                    settlement, firstFuture.accrualEndDate(),
                    firstFuture.refPeriodStartDate(), firstFuture.refPeriodEndDate(), freq);
            BigDecimal fullDcf = firstFuture.dayCountFraction();
            w = fullDcf.compareTo(BigDecimal.ZERO) == 0
                    ? BigDecimal.ONE
                    : remDcf.divide(fullDcf, PrecisionPolicy.INTERMEDIATE_MC);
        }

        if (futureIndex == 0) {
            return w;
        }
        return w.add(BigDecimal.valueOf(futureIndex), PrecisionPolicy.INTERMEDIATE_MC);
    }

    private void validateYield(Bond bond, BigDecimal marketYield) {
        CompoundingConvention compounding = bond.getCompoundingConvention();
        if (compounding == CompoundingConvention.PERIODIC) {
            int freq = bond.getEffectiveCompoundingFrequency();
            BigDecimal base = BigDecimal.ONE.add(
                    marketYield.divide(BigDecimal.valueOf(freq), PrecisionPolicy.INTERMEDIATE_MC),
                    PrecisionPolicy.INTERMEDIATE_MC);
            if (base.compareTo(BigDecimal.ZERO) <= 0) {
                throw new InvalidYieldException(
                        "Yield must satisfy 1 + y/f > 0 for PERIODIC compounding; got y=" + marketYield + ", f=" + freq);
            }
        } else if (compounding == CompoundingConvention.ANNUAL) {
            if (BigDecimal.ONE.add(marketYield, PrecisionPolicy.INTERMEDIATE_MC).compareTo(BigDecimal.ZERO) <= 0) {
                throw new InvalidYieldException(
                        "Yield must satisfy 1 + y > 0 for ANNUAL compounding; got y=" + marketYield);
            }
        }
    }
}
