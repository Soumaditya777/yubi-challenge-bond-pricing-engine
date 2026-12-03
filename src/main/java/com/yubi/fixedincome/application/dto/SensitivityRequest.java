package com.yubi.fixedincome.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record SensitivityRequest(
        @NotNull(message = "bond is required")
        @Valid
        BondRequest bond,

        @NotNull(message = "marketYield is required")
        @Schema(example = "0.0685")
        BigDecimal marketYield,

        @Size(max = 50, message = "At most 50 shock scenarios may be evaluated per request")
        @Schema(example = "[-100, -50, -25, 25, 50, 100]")
        List<Integer> shocksBps
) {
}
