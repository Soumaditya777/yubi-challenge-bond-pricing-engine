package com.yubi.fixedincome.application.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CashFlowScheduleResponse(
        String bondId,
        LocalDate settlementDate,
        int totalPeriods,
        int futurePeriods,
        BigDecimal accruedInterest,
        List<CashFlowItemResponse> allCashFlows,
        List<CashFlowItemResponse> futureCashFlows
) {
}
