package com.yubi.fixedincome.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;

@Schema(description = "Request to price a bond using either an explicit yield or a market-data snapshot")
public record PriceRequest(
        @NotNull(message = "bond is required")
        @Valid
        BondRequest bond,

        @Schema(description = "Explicit annualized market yield in decimal form (e.g., 0.0685 for 6.85%)", example = "0.0685")
        BigDecimal marketYield,

        @Schema(description = "Optional market-data snapshot ID for deterministic replay")
        String snapshotId,

        @Schema(description = "Optional market-data snapshot version")
        Long snapshotVersion,

        @Schema(description = "Optional evaluation timestamp (defaults to current UTC instant)")
        Instant evaluationTimestamp
) {
}
