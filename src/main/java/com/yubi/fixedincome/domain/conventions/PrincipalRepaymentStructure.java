package com.yubi.fixedincome.domain.conventions;

/**
 * Supported principal repayment structures.
 */
public enum PrincipalRepaymentStructure {
    /**
     * Full face value repaid at maturity (standard bullet bond).
     */
    BULLET,

    /**
     * Equal principal installments repaid on each coupon date, with any rounding remainder
     * settled on the final maturity date.
     */
    EQUAL_PRINCIPAL
}
