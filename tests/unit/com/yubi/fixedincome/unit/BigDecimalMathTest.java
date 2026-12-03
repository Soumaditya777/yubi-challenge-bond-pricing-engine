package com.yubi.fixedincome.unit;

import com.yubi.fixedincome.domain.conventions.BigDecimalMath;
import com.yubi.fixedincome.domain.conventions.PrecisionPolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BigDecimalMathTest {

    @Test
    void powHandlesIntegerAndFractionalExponentsWithHighPrecision() {
        BigDecimal base = new BigDecimal("1.05");
        BigDecimal half = new BigDecimal("0.5");

        // sqrt(1.05) = 1.024695076595959838322103868052105...
        BigDecimal result = BigDecimalMath.pow(base, half, PrecisionPolicy.INTERMEDIATE_MC);
        BigDecimal expected = new BigDecimal("1.0246950765959598383221038680521");
        assertThat(result.subtract(expected).abs()).isLessThan(new BigDecimal("1E-28"));

        // Negative fractional exponent: (1.035)^(-3.5)
        BigDecimal negResult = BigDecimalMath.pow(
                new BigDecimal("1.035"), new BigDecimal("-3.5"), PrecisionPolicy.INTERMEDIATE_MC);
        BigDecimal inverse = BigDecimalMath.pow(
                new BigDecimal("1.035"), new BigDecimal("3.5"), PrecisionPolicy.INTERMEDIATE_MC);
        BigDecimal product = negResult.multiply(inverse, MathContext.DECIMAL128);
        assertThat(product.subtract(BigDecimal.ONE).abs()).isLessThan(new BigDecimal("1E-30"));
    }

    @Test
    void powRejectsNonPositiveBaseForFractionalExponent() {
        assertThatThrownBy(() -> BigDecimalMath.pow(
                new BigDecimal("-1.02"), new BigDecimal("0.5"), PrecisionPolicy.INTERMEDIATE_MC))
                .isInstanceOf(ArithmeticException.class);
    }
}
