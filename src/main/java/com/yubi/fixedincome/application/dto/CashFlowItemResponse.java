package com.yubi.fixedincome.application.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CashFlowItemResponse(
        int periodNumber,
        LocalDate accrualStartDate,
        LocalDate accrualEndDate,
        LocalDate paymentDate,
        BigDecimal dayCountFraction,
        BigDecimal couponAmount,
        BigDecimal principalAmount,
        BigDecimal totalAmount,
        boolean stub
) {
}
