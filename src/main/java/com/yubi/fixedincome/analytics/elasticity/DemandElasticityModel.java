package com.yubi.fixedincome.analytics.elasticity;

import com.yubi.fixedincome.domain.conventions.BigDecimalMath;
import com.yubi.fixedincome.domain.conventions.PrecisionPolicy;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Quantitative Price Elasticity of Demand model for fixed-income primary/secondary allocation.
 * <p>
 * Kept strictly separate from fundamental discounted cash-flow bond valuation.
 * <p>
 * Mathematical Formulation:
 * <ul>
 *   <li>Constant-elasticity demand curve: {@code Q(P) = Q_0 * (P / P_0)^epsilon}, where
 *       {@code P_0 > 0} is baseline dirty/clean price, {@code Q_0 > 0} is baseline demanded
 *       notional/units, and {@code epsilon} is the dimensionless price elasticity coefficient
 *       (typically negative for normal investor demand).</li>
 *   <li>Point Elasticity: {@code E_d = (dQ / Q) / (dP / P) = epsilon}.</li>
 *   <li>Arc Elasticity (Midpoint Formula):
 *       {@code E_arc = ((Q_1 - Q_0) / ((Q_1 + Q_0)/2)) / ((P_1 - P_0) / ((P_1 + P_0)/2))}.</li>
 *   <li>Yield-to-Demand Semi-Elasticity:
 *       {@code (1/Q) * dQ/dy = epsilon * (-ModifiedDuration)}, measuring percentage change
 *       in demanded quantity per unit change in yield.</li>
 * </ul>
 */
public final class DemandElasticityModel {

    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /**
     * Evaluates projected demand and arc/point elasticity for a price change from
     * {@code baselinePrice} to {@code shockedPrice}.
     */
    public ElasticityResult evaluate(BigDecimal baselinePrice,
                                     BigDecimal shockedPrice,
                                     BigDecimal baselineQuantity,
                                     BigDecimal elasticityCoefficient,
                                     BigDecimal modifiedDuration) {
        Objects.requireNonNull(baselinePrice, "baselinePrice must not be null");
        Objects.requireNonNull(shockedPrice, "shockedPrice must not be null");
        Objects.requireNonNull(baselineQuantity, "baselineQuantity must not be null");
        Objects.requireNonNull(elasticityCoefficient, "elasticityCoefficient must not be null");
        Objects.requireNonNull(modifiedDuration, "modifiedDuration must not be null");

        if (baselinePrice.compareTo(BigDecimal.ZERO) <= 0 || shockedPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Prices must be strictly positive for elasticity calculation");
        }
        if (baselineQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("baselineQuantity must be strictly positive");
        }

        BigDecimal priceRatio = shockedPrice.divide(baselinePrice, PrecisionPolicy.INTERMEDIATE_MC);
        BigDecimal demandFactor = BigDecimalMath.pow(priceRatio, elasticityCoefficient, PrecisionPolicy.INTERMEDIATE_MC);
        BigDecimal projectedQuantity = baselineQuantity.multiply(demandFactor, PrecisionPolicy.INTERMEDIATE_MC);

        BigDecimal priceChangePct = shockedPrice.subtract(baselinePrice, PrecisionPolicy.INTERMEDIATE_MC)
                .divide(baselinePrice, PrecisionPolicy.INTERMEDIATE_MC)
                .multiply(HUNDRED, PrecisionPolicy.INTERMEDIATE_MC);

        BigDecimal quantityChangePct = projectedQuantity.subtract(baselineQuantity, PrecisionPolicy.INTERMEDIATE_MC)
                .divide(baselineQuantity, PrecisionPolicy.INTERMEDIATE_MC)
                .multiply(HUNDRED, PrecisionPolicy.INTERMEDIATE_MC);

        BigDecimal arcElasticity;
        if (shockedPrice.compareTo(baselinePrice) == 0) {
            arcElasticity = elasticityCoefficient;
        } else {
            BigDecimal avgQ = baselineQuantity.add(projectedQuantity, PrecisionPolicy.INTERMEDIATE_MC)
                    .divide(TWO, PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal avgP = baselinePrice.add(shockedPrice, PrecisionPolicy.INTERMEDIATE_MC)
                    .divide(TWO, PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal pctQMid = projectedQuantity.subtract(baselineQuantity, PrecisionPolicy.INTERMEDIATE_MC)
                    .divide(avgQ, PrecisionPolicy.INTERMEDIATE_MC);
            BigDecimal pctPMid = shockedPrice.subtract(baselinePrice, PrecisionPolicy.INTERMEDIATE_MC)
                    .divide(avgP, PrecisionPolicy.INTERMEDIATE_MC);
            arcElasticity = pctQMid.divide(pctPMid, PrecisionPolicy.INTERMEDIATE_MC);
        }

        BigDecimal yieldToDemandSensitivity = elasticityCoefficient
                .multiply(modifiedDuration.negate(), PrecisionPolicy.INTERMEDIATE_MC);

        return new ElasticityResult(
                baselinePrice.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                shockedPrice.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                baselineQuantity.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                projectedQuantity.setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                priceChangePct.setScale(PrecisionPolicy.ANALYTICS_SCALE, PrecisionPolicy.ROUNDING_MODE),
                quantityChangePct.setScale(PrecisionPolicy.ANALYTICS_SCALE, PrecisionPolicy.ROUNDING_MODE),
                elasticityCoefficient.setScale(PrecisionPolicy.ANALYTICS_SCALE, PrecisionPolicy.ROUNDING_MODE),
                arcElasticity.setScale(PrecisionPolicy.ANALYTICS_SCALE, PrecisionPolicy.ROUNDING_MODE),
                yieldToDemandSensitivity.setScale(PrecisionPolicy.ANALYTICS_SCALE, PrecisionPolicy.ROUNDING_MODE),
                "ISOELASTIC_POWER_AND_MIDPOINT_ARC"
        );
    }
}
