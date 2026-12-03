package com.yubi.fixedincome.domain.conventions;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Pure {@link BigDecimal} transcendental and fractional-power arithmetic.
 * <p>
 * Accuracy & Limitations:
 * <ul>
 *   <li>Computes {@code base^exponent} via {@code exp(exponent * ln(base))} without
 *       converting intermediate values to IEEE-754 {@code double}.</li>
 *   <li>Internal working precision uses 40 significant digits (guard digits above
 *       {@link MathContext#DECIMAL128}) and rounds to the caller's {@link MathContext},
 *       achieving relative error &lt; 10^-30 for typical financial bases (0.01 to 100)
 *       and exponents (-100 to 100).</li>
 *   <li>Requires {@code base > 0} for non-integer exponents.</li>
 * </ul>
 */
public final class BigDecimalMath {

    private static final MathContext WORK_MC = new MathContext(42, RoundingMode.HALF_EVEN);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal LN2 = computeLn2();
    private static final BigDecimal HALF_LN2 = LN2.divide(TWO, WORK_MC);
    private static final BigDecimal EPSILON = new BigDecimal("1E-40");

    private BigDecimalMath() {
    }

    /**
     * Computes {@code base^exponent} using {@link BigDecimal} arithmetic.
     *
     * @param base     positive base (or non-zero for negative integer exponents)
     * @param exponent real exponent
     * @param mc       target {@link MathContext}
     * @return {@code base^exponent} rounded to {@code mc}
     */
    public static BigDecimal pow(BigDecimal base, BigDecimal exponent, MathContext mc) {
        if (base == null || exponent == null || mc == null) {
            throw new IllegalArgumentException("Base, exponent, and MathContext must not be null");
        }
        if (exponent.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ONE.round(mc);
        }
        if (base.compareTo(BigDecimal.ZERO) == 0) {
            if (exponent.compareTo(BigDecimal.ZERO) > 0) {
                return BigDecimal.ZERO.round(mc);
            }
            throw new ArithmeticException("Zero cannot be raised to a negative power");
        }
        if (base.compareTo(BigDecimal.ONE) == 0) {
            return BigDecimal.ONE.round(mc);
        }

        // Fast exact path for integer exponents
        if (isIntegral(exponent)) {
            int n = exponent.intValueExact();
            if (n >= 0) {
                return base.pow(n, mc);
            }
            BigDecimal positivePow = base.pow(-n, WORK_MC);
            return BigDecimal.ONE.divide(positivePow, mc);
        }

        if (base.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ArithmeticException("Base must be strictly positive for fractional exponent: " + base);
        }

        BigDecimal lnBase = ln(base, WORK_MC);
        BigDecimal product = exponent.multiply(lnBase, WORK_MC);
        return exp(product, WORK_MC).round(mc);
    }

    /**
     * Computes natural logarithm {@code ln(x)} for {@code x > 0} using argument reduction
     * by powers of 2 and the rapidly converging {@code 2 * atanh((m-1)/(m+1))} series.
     */
    public static BigDecimal ln(BigDecimal x, MathContext mc) {
        if (x.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ArithmeticException("ln(x) undefined for x <= 0: " + x);
        }
        if (x.compareTo(BigDecimal.ONE) == 0) {
            return BigDecimal.ZERO.round(mc);
        }

        // Reduce x = m * 2^k with m in [0.5, 1.5]
        int k = 0;
        BigDecimal m = x;
        BigDecimal lowerBound = new BigDecimal("0.5");
        BigDecimal upperBound = new BigDecimal("1.5");

        while (m.compareTo(upperBound) > 0) {
            m = m.divide(TWO, WORK_MC);
            k++;
        }
        while (m.compareTo(lowerBound) < 0) {
            m = m.multiply(TWO, WORK_MC);
            k--;
        }

        // y = (m - 1) / (m + 1), ln(m) = 2 * sum_{j=0..} y^(2j+1) / (2j+1)
        BigDecimal y = m.subtract(BigDecimal.ONE, WORK_MC)
                .divide(m.add(BigDecimal.ONE, WORK_MC), WORK_MC);
        BigDecimal y2 = y.multiply(y, WORK_MC);

        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal term = y;
        int denom = 1;
        while (term.abs().compareTo(EPSILON) > 0) {
            sum = sum.add(term.divide(BigDecimal.valueOf(denom), WORK_MC), WORK_MC);
            term = term.multiply(y2, WORK_MC);
            denom += 2;
        }
        BigDecimal lnM = sum.multiply(TWO, WORK_MC);

        if (k == 0) {
            return lnM.round(mc);
        }
        BigDecimal kLn2 = LN2.multiply(BigDecimal.valueOf(k), WORK_MC);
        return lnM.add(kLn2, WORK_MC).round(mc);
    }

    /**
     * Computes {@code exp(x)} using argument reduction {@code x = k * ln(2) + r}
     * with {@code |r| <= ln(2)/2}, followed by Taylor series for {@code exp(r)}.
     */
    public static BigDecimal exp(BigDecimal x, MathContext mc) {
        if (x.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ONE.round(mc);
        }

        // k = round(x / ln(2))
        BigDecimal kDec = x.divide(LN2, WORK_MC).setScale(0, RoundingMode.HALF_EVEN);
        int k = kDec.intValueExact();
        BigDecimal r = x.subtract(LN2.multiply(BigDecimal.valueOf(k), WORK_MC), WORK_MC);

        // Ensure |r| <= ln(2)/2 (adjust k by +/-1 if needed due to rounding)
        while (r.compareTo(HALF_LN2) > 0) {
            r = r.subtract(LN2, WORK_MC);
            k++;
        }
        while (r.compareTo(HALF_LN2.negate()) < 0) {
            r = r.add(LN2, WORK_MC);
            k--;
        }

        // Taylor series: sum_{n=0..} r^n / n!
        BigDecimal sum = BigDecimal.ONE;
        BigDecimal term = BigDecimal.ONE;
        int n = 1;
        while (term.abs().compareTo(EPSILON) > 0) {
            term = term.multiply(r, WORK_MC).divide(BigDecimal.valueOf(n), WORK_MC);
            sum = sum.add(term, WORK_MC);
            n++;
        }

        if (k == 0) {
            return sum.round(mc);
        }
        BigDecimal scaleFactor = k > 0
                ? TWO.pow(k, WORK_MC)
                : BigDecimal.ONE.divide(TWO.pow(-k, WORK_MC), WORK_MC);
        return sum.multiply(scaleFactor, WORK_MC).round(mc);
    }

    private static boolean isIntegral(BigDecimal value) {
        return value.stripTrailingZeros().scale() <= 0;
    }

    private static BigDecimal computeLn2() {
        // ln(2) = 2 * atanh(1/3) = 2 * sum_{j=0..} (1/3)^(2j+1) / (2j+1)
        BigDecimal oneThird = BigDecimal.ONE.divide(BigDecimal.valueOf(3), WORK_MC);
        BigDecimal oneNinth = oneThird.multiply(oneThird, WORK_MC);
        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal term = oneThird;
        int denom = 1;
        BigDecimal threshold = new BigDecimal("1E-42");
        while (term.abs().compareTo(threshold) > 0) {
            sum = sum.add(term.divide(BigDecimal.valueOf(denom), WORK_MC), WORK_MC);
            term = term.multiply(oneNinth, WORK_MC);
            denom += 2;
        }
        return sum.multiply(TWO, WORK_MC);
    }
}
