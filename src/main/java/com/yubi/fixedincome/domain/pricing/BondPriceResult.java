package com.yubi.fixedincome.domain.pricing;

import java.math.BigDecimal;

/**
 * Immutable valuation output for a bond at a given market yield.
 * <p>
 * Invariant: {@code cleanPrice.compareTo(dirtyPrice.subtract(accruedInterest)) == 0}.
 */
public record BondPriceResult(
        BigDecimal dirtyPrice,
        BigDecimal accruedInterest,
        BigDecimal cleanPrice,
        BigDecimal pvOfCoupons,
        BigDecimal pvOfPrincipal,
        BigDecimal marketYield,
        String currency,
        int futureCashFlowCount
) {
}
