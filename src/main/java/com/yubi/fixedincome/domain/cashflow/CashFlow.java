package com.yubi.fixedincome.domain.cashflow;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Immutable representation of a single scheduled cash flow.
 */
public record CashFlow(
        int periodNumber,
        LocalDate accrualStartDate,
        LocalDate accrualEndDate,
        LocalDate paymentDate,
        LocalDate refPeriodStartDate,
        LocalDate refPeriodEndDate,
        BigDecimal dayCountFraction,
        BigDecimal couponAmount,
        BigDecimal principalAmount,
        BigDecimal totalAmount,
        boolean stub
) {
}
