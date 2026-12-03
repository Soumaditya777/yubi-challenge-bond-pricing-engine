package com.yubi.fixedincome.application.dto;

import com.yubi.fixedincome.domain.conventions.BusinessDayConvention;
import com.yubi.fixedincome.domain.conventions.CompoundingConvention;
import com.yubi.fixedincome.domain.conventions.CouponFrequency;
import com.yubi.fixedincome.domain.conventions.DayCountConvention;
import com.yubi.fixedincome.domain.conventions.PrincipalRepaymentStructure;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Bond term-sheet specification")
public record BondRequest(
        @Schema(example = "IN-GSEC-2034")
        String bondId,

        @NotNull(message = "faceValue is required")
        @Positive(message = "faceValue must be strictly positive")
        @Schema(example = "1000.00")
        BigDecimal faceValue,

        @NotNull(message = "couponRate is required")
        @DecimalMin(value = "0.0", inclusive = true, message = "couponRate must be non-negative")
        @Schema(example = "0.0718")
        BigDecimal couponRate,

        @NotNull(message = "issueDate is required")
        @Schema(example = "2024-01-15")
        LocalDate issueDate,

        @NotNull(message = "settlementDate is required")
        @Schema(example = "2024-07-15")
        LocalDate settlementDate,

        @NotNull(message = "maturityDate is required")
        @Schema(example = "2034-01-15")
        LocalDate maturityDate,

        @NotNull(message = "couponFrequency is required")
        @Schema(example = "SEMIANNUAL")
        CouponFrequency couponFrequency,

        @NotNull(message = "dayCountConvention is required")
        @Schema(example = "ACT_ACT_ICMA")
        DayCountConvention dayCountConvention,

        @Schema(example = "PERIODIC")
        CompoundingConvention compoundingConvention,

        @NotBlank(message = "currency is required")
        @Pattern(regexp = "^[A-Z]{3}$", message = "currency must be a 3-letter uppercase ISO code")
        @Schema(example = "INR")
        String currency,

        @Schema(example = "BULLET")
        PrincipalRepaymentStructure principalRepaymentStructure,

        @Schema(example = "NONE")
        BusinessDayConvention businessDayConvention,

        LocalDate firstCouponDate,
        LocalDate penultimateCouponDate,
        boolean endOfMonth
) {
}
