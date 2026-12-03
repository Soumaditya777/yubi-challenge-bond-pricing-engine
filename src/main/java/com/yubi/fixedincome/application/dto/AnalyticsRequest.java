package com.yubi.fixedincome.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.List;

public record AnalyticsRequest(
        @NotNull(message = "bond is required")
        @Valid
        BondRequest bond,

        @NotNull(message = "marketYield is required")
        @Schema(example = "0.0685")
        BigDecimal marketYield,

        @Schema(description = "Yield shock in bps for elasticity evaluation (defaults to 25 bps)", example = "25")
        Integer elasticityShockBps,

        @Positive(message = "baselineQuantity must be strictly positive")
        @Schema(description = "Baseline demanded quantity/notional (defaults to 1000000)", example = "1000000")
        BigDecimal baselineQuantity,

        @Schema(description = "Price elasticity coefficient epsilon (defaults to -1.50)", example = "-1.50")
        BigDecimal elasticityCoefficient,

        List<Integer> shocksBps
) {
}
