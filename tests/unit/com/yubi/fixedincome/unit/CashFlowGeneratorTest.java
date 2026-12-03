package com.yubi.fixedincome.unit;

import com.yubi.fixedincome.domain.bond.Bond;
import com.yubi.fixedincome.domain.cashflow.CashFlowGenerator;
import com.yubi.fixedincome.domain.cashflow.CashFlowSchedule;
import com.yubi.fixedincome.domain.conventions.BusinessDayConvention;
import com.yubi.fixedincome.domain.conventions.CompoundingConvention;
import com.yubi.fixedincome.domain.conventions.ConfigurableHolidayCalendar;
import com.yubi.fixedincome.domain.conventions.CouponFrequency;
import com.yubi.fixedincome.domain.conventions.DayCountConvention;
import com.yubi.fixedincome.domain.conventions.PrincipalRepaymentStructure;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CashFlowGeneratorTest {

    @Test
    void generatesShortFirstAndFinalStubPeriods() {
        Bond bond = Bond.builder()
                .bondId("STUB-TEST")
                .faceValue(new BigDecimal("1000"))
                .couponRate(new BigDecimal("0.06"))
                .issueDate(LocalDate.of(2024, 2, 1))
                .settlementDate(LocalDate.of(2024, 3, 1))
                .maturityDate(LocalDate.of(2025, 10, 1))
                .firstCouponDate(LocalDate.of(2024, 6, 1))
                .penultimateCouponDate(LocalDate.of(2025, 6, 1))
                .couponFrequency(CouponFrequency.SEMIANNUAL)
                .dayCountConvention(DayCountConvention.ACT_ACT_ICMA)
                .currency("USD")
                .build();

        CashFlowSchedule schedule = new CashFlowGenerator().generate(bond);
        assertThat(schedule.allCashFlows()).hasSize(4);
        assertThat(schedule.allCashFlows().get(0).stub()).isTrue();
        assertThat(schedule.allCashFlows().get(0).accrualEndDate()).isEqualTo(LocalDate.of(2024, 6, 1));
        assertThat(schedule.allCashFlows().get(1).stub()).isFalse();
        assertThat(schedule.allCashFlows().get(2).stub()).isFalse();
        assertThat(schedule.allCashFlows().get(3).stub()).isTrue();
        assertThat(schedule.allCashFlows().get(3).accrualStartDate()).isEqualTo(LocalDate.of(2025, 6, 1));
    }

    @Test
    void adjustsPaymentDatesForWeekendsAndHolidaysWithoutMutatingAccrualDates() {
        // 2024-06-15 is a Saturday; 2024-06-17 is a configured holiday -> FOLLOWING moves to 2024-06-18
        ConfigurableHolidayCalendar calendar = new ConfigurableHolidayCalendar(
                Set.of(LocalDate.of(2024, 6, 17)));
        CashFlowGenerator generator = new CashFlowGenerator(calendar);

        Bond bond = Bond.builder()
                .faceValue(new BigDecimal("1000"))
                .couponRate(new BigDecimal("0.05"))
                .issueDate(LocalDate.of(2023, 12, 15))
                .settlementDate(LocalDate.of(2024, 1, 10))
                .maturityDate(LocalDate.of(2024, 6, 15))
                .couponFrequency(CouponFrequency.SEMIANNUAL)
                .dayCountConvention(DayCountConvention.ACT_365_FIXED)
                .businessDayConvention(BusinessDayConvention.FOLLOWING)
                .currency("USD")
                .build();

        CashFlowSchedule schedule = generator.generate(bond);
        assertThat(schedule.allCashFlows()).hasSize(1);
        assertThat(schedule.allCashFlows().get(0).accrualEndDate()).isEqualTo(LocalDate.of(2024, 6, 15));
        assertThat(schedule.allCashFlows().get(0).paymentDate()).isEqualTo(LocalDate.of(2024, 6, 18));
    }

    @Test
    void equalPrincipalAmortizationRepaysFullFaceValue() {
        Bond bond = Bond.builder()
                .faceValue(new BigDecimal("1000"))
                .couponRate(new BigDecimal("0.08"))
                .issueDate(LocalDate.of(2024, 1, 1))
                .settlementDate(LocalDate.of(2024, 1, 1))
                .maturityDate(LocalDate.of(2027, 1, 1))
                .couponFrequency(CouponFrequency.ANNUAL)
                .dayCountConvention(DayCountConvention.THIRTY_360_US)
                .compoundingConvention(CompoundingConvention.ANNUAL)
                .principalRepaymentStructure(PrincipalRepaymentStructure.EQUAL_PRINCIPAL)
                .currency("USD")
                .build();

        CashFlowSchedule schedule = new CashFlowGenerator().generate(bond);
        assertThat(schedule.allCashFlows()).hasSize(3);
        BigDecimal totalPrincipal = schedule.allCashFlows().stream()
                .map(cf -> cf.principalAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalPrincipal).isEqualByComparingTo("1000.00");
    }
}
