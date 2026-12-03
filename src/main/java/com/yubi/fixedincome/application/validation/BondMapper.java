package com.yubi.fixedincome.application.validation;

import com.yubi.fixedincome.application.dto.BondRequest;
import com.yubi.fixedincome.domain.bond.Bond;
import com.yubi.fixedincome.domain.conventions.BusinessDayConvention;
import com.yubi.fixedincome.domain.conventions.CompoundingConvention;
import com.yubi.fixedincome.domain.conventions.PrincipalRepaymentStructure;

/**
 * Maps validated {@link BondRequest} DTOs to immutable {@link Bond} domain objects.
 */
public final class BondMapper {

    private BondMapper() {
    }

    public static Bond toDomain(BondRequest req) {
        return Bond.builder()
                .bondId(req.bondId())
                .faceValue(req.faceValue())
                .couponRate(req.couponRate())
                .issueDate(req.issueDate())
                .settlementDate(req.settlementDate())
                .maturityDate(req.maturityDate())
                .couponFrequency(req.couponFrequency())
                .dayCountConvention(req.dayCountConvention())
                .compoundingConvention(req.compoundingConvention() != null
                        ? req.compoundingConvention()
                        : CompoundingConvention.PERIODIC)
                .currency(req.currency())
                .principalRepaymentStructure(req.principalRepaymentStructure() != null
                        ? req.principalRepaymentStructure()
                        : PrincipalRepaymentStructure.BULLET)
                .businessDayConvention(req.businessDayConvention() != null
                        ? req.businessDayConvention()
                        : BusinessDayConvention.NONE)
                .firstCouponDate(req.firstCouponDate())
                .penultimateCouponDate(req.penultimateCouponDate())
                .endOfMonth(req.endOfMonth())
                .build();
    }
}
