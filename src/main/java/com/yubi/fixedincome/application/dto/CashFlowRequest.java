package com.yubi.fixedincome.application.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record CashFlowRequest(
        @NotNull(message = "bond is required")
        @Valid
        BondRequest bond
) {
}
