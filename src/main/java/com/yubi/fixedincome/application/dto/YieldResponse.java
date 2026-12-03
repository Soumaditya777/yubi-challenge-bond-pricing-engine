package com.yubi.fixedincome.application.dto;

import java.math.BigDecimal;

public record YieldResponse(
        String bondId,
        BigDecimal yieldToMaturity,
        int iterations,
        BigDecimal residualPriceError,
        String methodUsed,
        boolean converged
) {
}
