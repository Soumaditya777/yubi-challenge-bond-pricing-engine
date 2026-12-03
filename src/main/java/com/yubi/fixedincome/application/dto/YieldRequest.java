package com.yubi.fixedincome.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

@Schema(description = "Request to solve Yield-to-Maturity from a clean or dirty bond price")
public record YieldRequest(
        @NotNull(message = "bond is required")
        @Valid
        BondRequest bond,

        @NotNull(message = "targetPrice is required")
        @Positive(message = "targetPrice must be strictly positive")
        @Schema(example = "1023.50")
        BigDecimal targetPrice,

        @Schema(description = "True if targetPrice is clean price; false if dirty price", example = "true")
        boolean cleanPrice,

        @Schema(description = "Convergence tolerance (defaults to 1E-10)", example = "1E-10")
        BigDecimal tolerance,

        @Min(1)
        @Max(1000)
        @Schema(description = "Maximum solver iterations (defaults to 200)", example = "200")
        Integer maxIterations,

        @Schema(description = "Use safeguarded Newton-Raphson (true) or pure bisection (false)", example = "true")
        Boolean useSafeguardedNewton
) {
}
