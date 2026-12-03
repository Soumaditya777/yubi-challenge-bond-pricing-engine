package com.yubi.fixedincome.analytics.elasticity;

import java.math.BigDecimal;

/**
 * Immutable output of the price elasticity of demand model.
 */
public record ElasticityResult(
        BigDecimal baselinePrice,
        BigDecimal shockedPrice,
        BigDecimal baselineQuantity,
        BigDecimal projectedQuantity,
        BigDecimal priceChangePct,
        BigDecimal quantityChangePct,
        BigDecimal pointElasticity,
        BigDecimal arcElasticity,
        BigDecimal yieldToDemandSensitivity,
        String methodology
) {
}
