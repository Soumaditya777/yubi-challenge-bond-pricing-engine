package com.yubi.fixedincome.unit;

import com.yubi.fixedincome.analytics.elasticity.DemandElasticityModel;
import com.yubi.fixedincome.analytics.elasticity.ElasticityResult;
import com.yubi.fixedincome.domain.bond.Bond;
import com.yubi.fixedincome.domain.conventions.CouponFrequency;
import com.yubi.fixedincome.domain.conventions.DayCountConvention;
import com.yubi.fixedincome.domain.pricing.BondPriceResult;
import com.yubi.fixedincome.domain.pricing.BondPricingEngine;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class BondPricingAndElasticityUnitTest {

    @Test
    void parBondOnCouponDatePricesAtExactFaceValueWithZeroAccrued() {
        Bond bond = Bond.builder()
                .faceValue(new BigDecimal("1000"))
                .couponRate(new BigDecimal("0.06"))
                .issueDate(LocalDate.of(2024, 1, 15))
                .settlementDate(LocalDate.of(2024, 7, 15))
                .maturityDate(LocalDate.of(2029, 7, 15))
                .couponFrequency(CouponFrequency.SEMIANNUAL)
                .dayCountConvention(DayCountConvention.ACT_ACT_ICMA)
                .currency("USD")
                .build();

        BondPriceResult result = new BondPricingEngine().price(bond, new BigDecimal("0.06"));
        assertThat(result.accruedInterest()).isEqualByComparingTo("0.00000000");
        assertThat(result.dirtyPrice()).isEqualByComparingTo("1000.00000000");
        assertThat(result.cleanPrice()).isEqualByComparingTo("1000.00000000");
    }

    @Test
    void demandElasticityComputesInverseDemandAndYieldSensitivity() {
        DemandElasticityModel model = new DemandElasticityModel();
        ElasticityResult result = model.evaluate(
                new BigDecimal("1000"),
                new BigDecimal("990"),
                new BigDecimal("1000000"),
                new BigDecimal("-1.50"),
                new BigDecimal("4.00")
        );

        assertThat(result.priceChangePct()).isEqualByComparingTo("-1.00000000");
        assertThat(result.projectedQuantity()).isGreaterThan(new BigDecimal("1000000"));
        assertThat(result.arcElasticity().subtract(new BigDecimal("-1.50")).abs())
                .isLessThan(new BigDecimal("0.001"));
        assertThat(result.yieldToDemandSensitivity()).isEqualByComparingTo("6.00000000");
    }
}
