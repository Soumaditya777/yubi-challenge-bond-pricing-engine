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
import java.util.ArrayList;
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
        List<BigDecimal> factors = discountFactors(bond, marketYield, schedule);

        for (int i = 0; i < futureFlows.size(); i++) {
            CashFlow cf = futureFlows.get(i);
            BigDecimal df = factors.get(i);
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
        List<BigDecimal> factors = discountFactors(bond, marketYield, schedule);
        BigDecimal rawDirty = BigDecimal.ZERO;
        for (int i = 0; i < futureFlows.size(); i++) {
            CashFlow cf = futureFlows.get(i);
            BigDecimal df = factors.get(i);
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
        return timesInYears(bond, schedule).get(futureIndex);
    }

    public List<BigDecimal> timesInYears(Bond bond, CashFlowSchedule schedule) {
        List<CashFlow> futureFlows = schedule.futureCashFlows();
        List<BigDecimal> times = new ArrayList<>(futureFlows.size());
        DayCountConvention dcc = bond.getDayCountConvention();
        if (bond.getCouponFrequency().isZeroCoupon()) {
            DayCountConvention effectiveDcc = dcc == DayCountConvention.ACT_ACT_ICMA
                    ? DayCountConvention.ACT_365_FIXED : dcc;
            for (CashFlow cf : futureFlows) {
                times.add(effectiveDcc.yearFraction(schedule.settlementDate(), cf.paymentDate()));
            }
        } else if (dcc == DayCountConvention.ACT_ACT_ICMA
                || bond.getCompoundingConvention() == CompoundingConvention.PERIODIC) {
            BigDecimal frequency = BigDecimal.valueOf(bond.getCouponFrequency().getPeriodsPerYear());
            for (BigDecimal exponent : periodicExponents(bond, schedule)) {
                times.add(exponent.divide(frequency, PrecisionPolicy.INTERMEDIATE_MC));
            }
        } else {
            for (CashFlow cf : futureFlows) {
                times.add(dcc.yearFraction(schedule.settlementDate(), cf.paymentDate()));
            }
        }
        return List.copyOf(times);
    }

    public List<BigDecimal> discountFactors(Bond bond, BigDecimal marketYield, CashFlowSchedule schedule) {
        validateYield(bond, marketYield);
        List<BigDecimal> factors = new ArrayList<>(schedule.futureCashFlows().size());
        if (bond.getCompoundingConvention() == CompoundingConvention.PERIODIC) {
            BigDecimal frequency = BigDecimal.valueOf(bond.getEffectiveCompoundingFrequency());
            BigDecimal base = BigDecimal.ONE.add(
                    marketYield.divide(frequency, PrecisionPolicy.INTERMEDIATE_MC),
                    PrecisionPolicy.INTERMEDIATE_MC);
            for (BigDecimal exponent : periodicExponents(bond, schedule)) {
                factors.add(BigDecimalMath.pow(base, exponent.negate(), PrecisionPolicy.INTERMEDIATE_MC));
            }
        } else if (bond.getCompoundingConvention() == CompoundingConvention.ANNUAL) {
            BigDecimal base = BigDecimal.ONE.add(marketYield, PrecisionPolicy.INTERMEDIATE_MC);
            for (BigDecimal time : timesInYears(bond, schedule)) {
                factors.add(BigDecimalMath.pow(base, time.negate(), PrecisionPolicy.INTERMEDIATE_MC));
            }
        } else {
            for (BigDecimal time : timesInYears(bond, schedule)) {
                BigDecimal exponent = marketYield.multiply(time, PrecisionPolicy.INTERMEDIATE_MC).negate();
                factors.add(BigDecimalMath.exp(exponent, PrecisionPolicy.INTERMEDIATE_MC));
            }
        }
        return List.copyOf(factors);
    }

    /**
     * Computes the discount factor DF(t) for a future cash flow at index {@code futureIndex}.
     */
    public BigDecimal discountFactor(Bond bond, BigDecimal marketYield, CashFlow cf,
                                     int futureIndex, CashFlowSchedule schedule) {
        return discountFactors(bond, marketYield, schedule).get(futureIndex);
    }

    private List<BigDecimal> periodicExponents(Bond bond, CashFlowSchedule schedule) {
        LocalDate settlement = schedule.settlementDate();
        List<CashFlow> futureFlows = schedule.futureCashFlows();
        if (futureFlows.isEmpty()) {
            return List.of();
        }
        if (bond.getCouponFrequency().isZeroCoupon()) {
            DayCountConvention dcc = bond.getDayCountConvention() == DayCountConvention.ACT_ACT_ICMA
                    ? DayCountConvention.ACT_365_FIXED
                    : bond.getDayCountConvention();
            List<BigDecimal> exponents = new ArrayList<>(futureFlows.size());
            for (CashFlow cf : futureFlows) {
                BigDecimal years = dcc.yearFraction(settlement, cf.paymentDate());
                exponents.add(years.multiply(BigDecimal.valueOf(bond.getEffectiveCompoundingFrequency()),
                        PrecisionPolicy.INTERMEDIATE_MC));
            }
            return List.copyOf(exponents);
        }
        List<CashFlow> allFlows = schedule.allCashFlows();
        List<BigDecimal> prefix = new ArrayList<>(allFlows.size() + 1);
        prefix.add(BigDecimal.ZERO);
        for (CashFlow period : allFlows) {
            BigDecimal periodUnits = couponPeriodUnits(bond, period,
                    period.accrualStartDate(), period.accrualEndDate());
            prefix.add(prefix.get(prefix.size() - 1).add(periodUnits, PrecisionPolicy.INTERMEDIATE_MC));
        }
        BigDecimal settlementPosition = couponPeriodPosition(bond, allFlows, prefix, settlement);
        List<BigDecimal> exponents = new ArrayList<>(futureFlows.size());
        for (CashFlow cf : futureFlows) {
            BigDecimal paymentPosition = couponPeriodPosition(bond, allFlows, prefix, cf.paymentDate());
            exponents.add(paymentPosition.subtract(settlementPosition, PrecisionPolicy.INTERMEDIATE_MC));
        }
        return List.copyOf(exponents);
    }

    private BigDecimal couponPeriodPosition(Bond bond, List<CashFlow> allFlows,
                                            List<BigDecimal> prefix, LocalDate date) {
        int low = 0;
        int high = allFlows.size() - 1;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (allFlows.get(mid).accrualEndDate().isBefore(date)) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        CashFlow period = allFlows.get(low);
        return prefix.get(low).add(
                couponPeriodUnits(bond, period, period.accrualStartDate(), date),
                PrecisionPolicy.INTERMEDIATE_MC);
    }

    private BigDecimal couponPeriodUnits(Bond bond, CashFlow cf, LocalDate start, LocalDate end) {
        int frequency = bond.getCouponFrequency().getPeriodsPerYear();
        DayCountConvention dcc = bond.getDayCountConvention();
        BigDecimal segmentDcf = cashFlowGenerator.accrualYearFraction(bond, cf, start, end);
        BigDecimal referencePeriodDcf = dcc.yearFraction(
                cf.refPeriodStartDate(), cf.refPeriodEndDate(),
                cf.refPeriodStartDate(), cf.refPeriodEndDate(), frequency);
        if (referencePeriodDcf.compareTo(BigDecimal.ZERO) == 0) {
            throw new IllegalArgumentException("Reference coupon period must have positive day-count fraction");
        }
        return segmentDcf.divide(referencePeriodDcf, PrecisionPolicy.INTERMEDIATE_MC);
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
