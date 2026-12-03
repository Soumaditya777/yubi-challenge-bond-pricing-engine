package com.yubi.fixedincome.domain.conventions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Supported day-count conventions with exact {@link BigDecimal} date arithmetic.
 * <p>
 * Explicitly implements:
 * <ul>
 *   <li>{@link #ACT_ACT_ICMA}: ICMA (ISMA-99) Actual/Actual using the regular coupon reference period.</li>
 *   <li>{@link #ACT_360}: Actual days divided by 360.</li>
 *   <li>{@link #ACT_365_FIXED}: Actual days divided by 365.</li>
 *   <li>{@link #THIRTY_360_US}: 30/360 US (SIFMA/NASD Bond Basis) with February end-of-month rules.</li>
 * </ul>
 */
public enum DayCountConvention {

    ACT_ACT_ICMA {
        @Override
        public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate,
                                       LocalDate refPeriodStart, LocalDate refPeriodEnd,
                                       int frequency) {
            validateDates(startDate, endDate);
            if (startDate.equals(endDate)) {
                return BigDecimal.ZERO;
            }
            if (refPeriodStart == null || refPeriodEnd == null || frequency <= 0) {
                throw new IllegalArgumentException(
                        "ACT/ACT ICMA requires non-null reference period [refPeriodStart, refPeriodEnd] and positive frequency");
            }
            long actualDays = ChronoUnit.DAYS.between(startDate, endDate);
            long refDays = ChronoUnit.DAYS.between(refPeriodStart, refPeriodEnd);
            if (refDays <= 0) {
                throw new IllegalArgumentException("Reference period must have positive length");
            }
            BigDecimal denominator = BigDecimal.valueOf(refDays)
                    .multiply(BigDecimal.valueOf(frequency), PrecisionPolicy.INTERMEDIATE_MC);
            return BigDecimal.valueOf(actualDays).divide(denominator, PrecisionPolicy.INTERMEDIATE_MC);
        }
    },

    ACT_360 {
        @Override
        public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate,
                                       LocalDate refPeriodStart, LocalDate refPeriodEnd,
                                       int frequency) {
            validateDates(startDate, endDate);
            if (startDate.equals(endDate)) {
                return BigDecimal.ZERO;
            }
            long actualDays = ChronoUnit.DAYS.between(startDate, endDate);
            return BigDecimal.valueOf(actualDays)
                    .divide(BigDecimal.valueOf(360), PrecisionPolicy.INTERMEDIATE_MC);
        }
    },

    ACT_365_FIXED {
        @Override
        public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate,
                                       LocalDate refPeriodStart, LocalDate refPeriodEnd,
                                       int frequency) {
            validateDates(startDate, endDate);
            if (startDate.equals(endDate)) {
                return BigDecimal.ZERO;
            }
            long actualDays = ChronoUnit.DAYS.between(startDate, endDate);
            return BigDecimal.valueOf(actualDays)
                    .divide(BigDecimal.valueOf(365), PrecisionPolicy.INTERMEDIATE_MC);
        }
    },

    THIRTY_360_US {
        @Override
        public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate,
                                       LocalDate refPeriodStart, LocalDate refPeriodEnd,
                                       int frequency) {
            validateDates(startDate, endDate);
            if (startDate.equals(endDate)) {
                return BigDecimal.ZERO;
            }
            int y1 = startDate.getYear();
            int m1 = startDate.getMonthValue();
            int d1 = startDate.getDayOfMonth();

            int y2 = endDate.getYear();
            int m2 = endDate.getMonthValue();
            int d2 = endDate.getDayOfMonth();

            boolean startLastDayOfFeb = (m1 == 2 && d1 == startDate.lengthOfMonth());
            boolean endLastDayOfFeb = (m2 == 2 && d2 == endDate.lengthOfMonth());

            if (startLastDayOfFeb && endLastDayOfFeb) {
                d2 = 30;
            }
            if (startLastDayOfFeb) {
                d1 = 30;
            }
            if (d2 == 31 && (d1 == 30 || d1 == 31)) {
                d2 = 30;
            }
            if (d1 == 31) {
                d1 = 30;
            }

            long days360 = 360L * (y2 - y1) + 30L * (m2 - m1) + (d2 - d1);
            return BigDecimal.valueOf(days360)
                    .divide(BigDecimal.valueOf(360), PrecisionPolicy.INTERMEDIATE_MC);
        }
    };

    public abstract BigDecimal yearFraction(LocalDate startDate, LocalDate endDate,
                                            LocalDate refPeriodStart, LocalDate refPeriodEnd,
                                            int frequency);

    /**
     * Convenience overload for conventions that do not require a reference coupon period.
     */
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate) {
        return yearFraction(startDate, endDate, null, null, 0);
    }

    private static void validateDates(LocalDate startDate, LocalDate endDate) {
        Objects.requireNonNull(startDate, "startDate must not be null");
        Objects.requireNonNull(endDate, "endDate must not be null");
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException(
                    "endDate (" + endDate + ") must not be before startDate (" + startDate + ")");
        }
    }
}
