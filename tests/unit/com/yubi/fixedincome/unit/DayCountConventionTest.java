package com.yubi.fixedincome.unit;

import com.yubi.fixedincome.domain.conventions.DayCountConvention;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DayCountConventionTest {

    @Test
    void thirty360UsHandles31stAndFebruaryEndOfMonthRules() {
        // 2024-01-31 to 2024-02-29 (leap year EOM): d1=30, d2=29? Wait: start is not Feb, so d1=30, d2=29 -> 29 days
        BigDecimal janToFeb = DayCountConvention.THIRTY_360_US.yearFraction(
                LocalDate.of(2024, 1, 31), LocalDate.of(2024, 2, 29));
        assertThat(janToFeb).isEqualByComparingTo(new BigDecimal("29").divide(BigDecimal.valueOf(360),
                com.yubi.fixedincome.domain.conventions.PrecisionPolicy.INTERMEDIATE_MC));

        // 2024-02-29 (last day of Feb) to 2024-03-31 -> d1=30, d2=30 -> 30/360
        BigDecimal febLeapToMar = DayCountConvention.THIRTY_360_US.yearFraction(
                LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 31));
        assertThat(febLeapToMar).isEqualByComparingTo(new BigDecimal("30").divide(BigDecimal.valueOf(360),
                com.yubi.fixedincome.domain.conventions.PrecisionPolicy.INTERMEDIATE_MC));

        // 2024-01-15 to 2024-07-15 -> exactly 0.5
        BigDecimal halfYear = DayCountConvention.THIRTY_360_US.yearFraction(
                LocalDate.of(2024, 1, 15), LocalDate.of(2024, 7, 15));
        assertThat(halfYear).isEqualByComparingTo("0.5");
    }

    @Test
    void act360AndAct365FixedProduceDistinctFractions() {
        LocalDate start = LocalDate.of(2024, 1, 1);
        LocalDate end = LocalDate.of(2024, 7, 1); // 182 days in 2024 (leap year)

        BigDecimal act360 = DayCountConvention.ACT_360.yearFraction(start, end);
        BigDecimal act365 = DayCountConvention.ACT_365_FIXED.yearFraction(start, end);

        assertThat(act360).isGreaterThan(act365);
        assertThat(act360.multiply(BigDecimal.valueOf(360)).subtract(BigDecimal.valueOf(182)).abs())
                .isLessThan(new BigDecimal("1E-30"));
        assertThat(act365.multiply(BigDecimal.valueOf(365)).subtract(BigDecimal.valueOf(182)).abs())
                .isLessThan(new BigDecimal("1E-30"));
    }

    @Test
    void actActIcmaRequiresReferencePeriodAndComputesExactRatio() {
        LocalDate start = LocalDate.of(2024, 1, 15);
        LocalDate end = LocalDate.of(2024, 7, 15);
        BigDecimal fullSemiPeriod = DayCountConvention.ACT_ACT_ICMA.yearFraction(start, end, start, end, 2);
        assertThat(fullSemiPeriod).isEqualByComparingTo("0.5");

        assertThatThrownBy(() -> DayCountConvention.ACT_ACT_ICMA.yearFraction(start, end))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
