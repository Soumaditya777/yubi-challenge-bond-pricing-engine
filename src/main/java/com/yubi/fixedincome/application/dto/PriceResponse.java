package com.yubi.fixedincome.application.dto;

import com.yubi.fixedincome.domain.market.MarketDataOrigin;

import java.math.BigDecimal;

public record PriceResponse(
        String bondId,
        BigDecimal dirtyPrice,
        BigDecimal accruedInterest,
        BigDecimal cleanPrice,
        BigDecimal pvOfCoupons,
        BigDecimal pvOfPrincipal,
        BigDecimal marketYield,
        String currency,
        int futureCashFlowCount,
        String snapshotId,
        Long snapshotVersion,
        MarketDataOrigin marketDataOrigin
) {
}
