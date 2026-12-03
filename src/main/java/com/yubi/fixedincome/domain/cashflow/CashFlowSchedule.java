package com.yubi.fixedincome.domain.cashflow;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Immutable cash-flow schedule for a bond, containing both the full lifecycle
 * schedule and the subset of future cash flows relative to the settlement date.
 */
public record CashFlowSchedule(
        List<CashFlow> allCashFlows,
        List<CashFlow> futureCashFlows,
        CashFlow currentAccrualPeriod,
        LocalDate settlementDate
) {
    public CashFlowSchedule {
        allCashFlows = List.copyOf(allCashFlows);
        futureCashFlows = List.copyOf(futureCashFlows);
    }

    public Optional<CashFlow> getCurrentAccrualPeriod() {
        return Optional.ofNullable(currentAccrualPeriod);
    }
}
