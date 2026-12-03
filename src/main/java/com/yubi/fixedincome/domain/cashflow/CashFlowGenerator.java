package com.yubi.fixedincome.domain.cashflow;

import com.yubi.fixedincome.domain.bond.Bond;
import com.yubi.fixedincome.domain.conventions.CouponFrequency;
import com.yubi.fixedincome.domain.conventions.DayCountConvention;
import com.yubi.fixedincome.domain.conventions.HolidayCalendar;
import com.yubi.fixedincome.domain.conventions.PrecisionPolicy;
import com.yubi.fixedincome.domain.conventions.PrincipalRepaymentStructure;
import com.yubi.fixedincome.domain.conventions.WeekendsOnlyCalendar;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Deterministic, thread-safe cash-flow schedule generator.
 * <p>
 * Dynamically constructs coupon and principal schedules from bond term-sheet
 * conventions, supporting annual/semiannual/quarterly/monthly/zero-coupon
 * frequencies, short and long stub periods, month-end roll preservation,
 * leap years, and business-day payment date adjustments.
 */
public final class CashFlowGenerator {

    private final HolidayCalendar holidayCalendar;

    public CashFlowGenerator() {
        this(WeekendsOnlyCalendar.INSTANCE);
    }

    public CashFlowGenerator(HolidayCalendar holidayCalendar) {
        this.holidayCalendar = Objects.requireNonNull(holidayCalendar, "holidayCalendar must not be null");
    }

    public CashFlowSchedule generate(Bond bond) {
        Objects.requireNonNull(bond, "bond must not be null");

        if (bond.getCouponFrequency().isZeroCoupon()) {
            return generateZeroCouponSchedule(bond);
        }

        List<PeriodSpec> periodSpecs = buildPeriods(bond);
        int totalPeriods = periodSpecs.size();

        List<CashFlow> allCashFlows = new ArrayList<>(totalPeriods);
        List<CashFlow> futureCashFlows = new ArrayList<>(totalPeriods);
        CashFlow currentAccrualPeriod = null;

        BigDecimal remainingPrincipal = bond.getFaceValue();
        BigDecimal equalInstallment = bond.getPrincipalRepaymentStructure() == PrincipalRepaymentStructure.EQUAL_PRINCIPAL
                ? bond.getFaceValue().divide(BigDecimal.valueOf(totalPeriods), PrecisionPolicy.PRICE_SCALE, RoundingMode.DOWN)
                : BigDecimal.ZERO;

        int freq = bond.getCouponFrequency().getPeriodsPerYear();
        DayCountConvention dcc = bond.getDayCountConvention();

        for (int i = 0; i < totalPeriods; i++) {
            PeriodSpec spec = periodSpecs.get(i);
            boolean isLast = (i == totalPeriods - 1);

            BigDecimal dcf = computePeriodDayCountFraction(
                    dcc, spec.start, spec.end, spec.refStart, spec.refEnd,
                    bond.getCouponFrequency(), bond.isEndOfMonth());

            BigDecimal coupon = remainingPrincipal
                    .multiply(bond.getCouponRate(), PrecisionPolicy.INTERMEDIATE_MC)
                    .multiply(dcf, PrecisionPolicy.INTERMEDIATE_MC);

            BigDecimal principal;
            if (isLast) {
                principal = remainingPrincipal;
            } else if (bond.getPrincipalRepaymentStructure() == PrincipalRepaymentStructure.EQUAL_PRINCIPAL) {
                principal = equalInstallment;
            } else {
                principal = BigDecimal.ZERO;
            }

            remainingPrincipal = remainingPrincipal.subtract(principal, PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal total = coupon.add(principal, PrecisionPolicy.INTERMEDIATE_MC);
            LocalDate paymentDate = holidayCalendar.adjust(spec.end, bond.getBusinessDayConvention());

            CashFlow cf = new CashFlow(
                    i + 1,
                    spec.start,
                    spec.end,
                    paymentDate,
                    spec.refStart,
                    spec.refEnd,
                    dcf,
                    coupon,
                    principal,
                    total,
                    spec.stub
            );

            allCashFlows.add(cf);

            if (paymentDate.isAfter(bond.getSettlementDate())) {
                futureCashFlows.add(cf);
            }
            if (!bond.getSettlementDate().isBefore(spec.start) && bond.getSettlementDate().isBefore(spec.end)) {
                currentAccrualPeriod = cf;
            }
        }

        return new CashFlowSchedule(allCashFlows, futureCashFlows, currentAccrualPeriod, bond.getSettlementDate());
    }

    /**
     * Calculates a day-count fraction for a segment associated with one contractual
     * coupon period, including notional-period splitting for ACT/ACT ICMA stubs.
     */
    public BigDecimal accrualYearFraction(Bond bond, CashFlow period,
                                          LocalDate start, LocalDate end) {
        Objects.requireNonNull(bond, "bond must not be null");
        Objects.requireNonNull(period, "period must not be null");
        Objects.requireNonNull(start, "start must not be null");
        Objects.requireNonNull(end, "end must not be null");
        return computePeriodDayCountFraction(
                bond.getDayCountConvention(), start, end,
                period.refPeriodStartDate(), period.refPeriodEndDate(),
                bond.getCouponFrequency(), bond.isEndOfMonth());
    }

    private CashFlowSchedule generateZeroCouponSchedule(Bond bond) {
        LocalDate paymentDate = holidayCalendar.adjust(bond.getMaturityDate(), bond.getBusinessDayConvention());
        BigDecimal dcf = bond.getDayCountConvention() == DayCountConvention.ACT_ACT_ICMA
                ? DayCountConvention.ACT_365_FIXED.yearFraction(bond.getIssueDate(), bond.getMaturityDate())
                : bond.getDayCountConvention().yearFraction(bond.getIssueDate(), bond.getMaturityDate());

        CashFlow maturityFlow = new CashFlow(
                1,
                bond.getIssueDate(),
                bond.getMaturityDate(),
                paymentDate,
                bond.getIssueDate(),
                bond.getMaturityDate(),
                dcf,
                BigDecimal.ZERO,
                bond.getFaceValue(),
                bond.getFaceValue(),
                false
        );

        List<CashFlow> all = List.of(maturityFlow);
        List<CashFlow> future = paymentDate.isAfter(bond.getSettlementDate()) ? all : List.of();
        return new CashFlowSchedule(all, future, null, bond.getSettlementDate());
    }

    private List<PeriodSpec> buildPeriods(Bond bond) {
        LocalDate issue = bond.getIssueDate();
        LocalDate maturity = bond.getMaturityDate();
        int months = bond.getCouponFrequency().getMonthsPerPeriod();
        boolean eom = bond.isEndOfMonth();

        LocalDate firstCoupon = bond.getFirstCouponDate();
        LocalDate penultimateCoupon = bond.getPenultimateCouponDate();

        if (firstCoupon != null && penultimateCoupon != null) {
            return buildBothStubs(issue, firstCoupon, penultimateCoupon, maturity, months, eom);
        } else if (firstCoupon != null) {
            return buildForwardFromFirstCoupon(issue, firstCoupon, maturity, months, eom);
        } else if (penultimateCoupon != null) {
            return buildBackwardFromPenultimate(issue, penultimateCoupon, maturity, months, eom);
        } else {
            return buildBackwardFromMaturity(issue, maturity, months, eom);
        }
    }

    private List<PeriodSpec> buildBackwardFromMaturity(LocalDate issue, LocalDate maturity,
                                                       int months, boolean eom) {
        List<LocalDate> dates = new ArrayList<>();
        dates.add(maturity);
        int step = 1;
        while (true) {
            LocalDate prev = stepDate(maturity, -step, months, eom);
            if (!prev.isAfter(issue)) {
                dates.add(issue);
                break;
            }
            dates.add(prev);
            step++;
        }
        Collections.reverse(dates);

        List<PeriodSpec> specs = new ArrayList<>(dates.size() - 1);
        for (int i = 0; i < dates.size() - 1; i++) {
            LocalDate start = dates.get(i);
            LocalDate end = dates.get(i + 1);
            LocalDate notionalStart = stepDate(end, -1, months, eom);
            boolean isStub = (i == 0 && !start.equals(notionalStart));
            specs.add(new PeriodSpec(start, end, isStub ? notionalStart : start, end, isStub));
        }
        return specs;
    }

    private List<PeriodSpec> buildForwardFromFirstCoupon(LocalDate issue, LocalDate firstCoupon,
                                                         LocalDate maturity, int months, boolean eom) {
        List<PeriodSpec> specs = new ArrayList<>();
        LocalDate notionalFirstStart = stepDate(firstCoupon, -1, months, eom);
        boolean firstStub = !issue.equals(notionalFirstStart);
        specs.add(new PeriodSpec(issue, firstCoupon, notionalFirstStart, firstCoupon, firstStub));

        LocalDate prev = firstCoupon;
        int step = 1;
        while (prev.isBefore(maturity)) {
            LocalDate next = stepDate(firstCoupon, step, months, eom);
            if (!next.isBefore(maturity)) {
                LocalDate notionalEnd = next;
                boolean lastStub = !maturity.equals(notionalEnd);
                specs.add(new PeriodSpec(prev, maturity, prev, notionalEnd, lastStub));
                break;
            }
            specs.add(new PeriodSpec(prev, next, prev, next, false));
            prev = next;
            step++;
        }
        return specs;
    }

    private List<PeriodSpec> buildBackwardFromPenultimate(LocalDate issue, LocalDate penultimate,
                                                          LocalDate maturity, int months, boolean eom) {
        List<LocalDate> prefixDates = new ArrayList<>();
        prefixDates.add(penultimate);
        int step = 1;
        while (true) {
            LocalDate prev = stepDate(penultimate, -step, months, eom);
            if (!prev.isAfter(issue)) {
                prefixDates.add(issue);
                break;
            }
            prefixDates.add(prev);
            step++;
        }
        Collections.reverse(prefixDates);

        List<PeriodSpec> specs = new ArrayList<>(prefixDates.size());
        for (int i = 0; i < prefixDates.size() - 1; i++) {
            LocalDate start = prefixDates.get(i);
            LocalDate end = prefixDates.get(i + 1);
            LocalDate notionalStart = stepDate(end, -1, months, eom);
            boolean isStub = (i == 0 && !start.equals(notionalStart));
            specs.add(new PeriodSpec(start, end, isStub ? notionalStart : start, end, isStub));
        }

        LocalDate notionalFinalEnd = stepDate(penultimate, 1, months, eom);
        boolean finalStub = !maturity.equals(notionalFinalEnd);
        specs.add(new PeriodSpec(penultimate, maturity, penultimate, notionalFinalEnd, finalStub));
        return specs;
    }

    private List<PeriodSpec> buildBothStubs(LocalDate issue, LocalDate firstCoupon,
                                            LocalDate penultimate, LocalDate maturity,
                                            int months, boolean eom) {
        List<PeriodSpec> specs = new ArrayList<>();
        LocalDate notionalFirstStart = stepDate(firstCoupon, -1, months, eom);
        boolean firstStub = !issue.equals(notionalFirstStart);
        specs.add(new PeriodSpec(issue, firstCoupon, notionalFirstStart, firstCoupon, firstStub));

        LocalDate prev = firstCoupon;
        int step = 1;
        while (prev.isBefore(penultimate)) {
            LocalDate next = stepDate(firstCoupon, step, months, eom);
            if (!next.isBefore(penultimate)) {
                boolean midStub = !penultimate.equals(next);
                specs.add(new PeriodSpec(prev, penultimate, prev, next, midStub));
                break;
            }
            specs.add(new PeriodSpec(prev, next, prev, next, false));
            prev = next;
            step++;
        }

        LocalDate notionalFinalEnd = stepDate(penultimate, 1, months, eom);
        boolean finalStub = !maturity.equals(notionalFinalEnd);
        specs.add(new PeriodSpec(penultimate, maturity, penultimate, notionalFinalEnd, finalStub));
        return specs;
    }

    private BigDecimal computePeriodDayCountFraction(DayCountConvention dcc,
                                                     LocalDate start, LocalDate end,
                                                     LocalDate refStart, LocalDate refEnd,
                                                     CouponFrequency frequency, boolean eom) {
        int f = frequency.getPeriodsPerYear();
        if (dcc != DayCountConvention.ACT_ACT_ICMA) {
            return dcc.yearFraction(start, end, refStart, refEnd, f);
        }
        Objects.requireNonNull(refStart, "ACT/ACT ICMA reference start must not be null");
        Objects.requireNonNull(refEnd, "ACT/ACT ICMA reference end must not be null");
        if (!end.isAfter(start)) {
            return DayCountConvention.ACT_ACT_ICMA.yearFraction(start, end, refStart, refEnd, f);
        }

        BigDecimal total = BigDecimal.ZERO;
        LocalDate cursor = start;
        int months = frequency.getMonthsPerPeriod();
        while (cursor.isBefore(end)) {
            LocalDate periodStart = refStart;
            LocalDate periodEnd = refEnd;
            while (cursor.isBefore(periodStart)) {
                periodEnd = periodStart;
                periodStart = stepDate(periodStart, -1, months, eom);
            }
            while (!cursor.isBefore(periodEnd)) {
                periodStart = periodEnd;
                periodEnd = stepDate(periodEnd, 1, months, eom);
            }
            LocalDate segmentEnd = end.isBefore(periodEnd) ? end : periodEnd;
            total = total.add(DayCountConvention.ACT_ACT_ICMA.yearFraction(
                    cursor, segmentEnd, periodStart, periodEnd, f), PrecisionPolicy.INTERMEDIATE_MC);
            cursor = segmentEnd;
        }
        return total;
    }

    private static LocalDate stepDate(LocalDate anchor, int periodOffset, int monthsPerPeriod, boolean endOfMonth) {
        LocalDate stepped = anchor.plusMonths((long) periodOffset * monthsPerPeriod);
        if (endOfMonth && anchor.getDayOfMonth() == anchor.lengthOfMonth()) {
            return stepped.withDayOfMonth(stepped.lengthOfMonth());
        }
        return stepped;
    }

    private record PeriodSpec(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd, boolean stub) {
    }
}
