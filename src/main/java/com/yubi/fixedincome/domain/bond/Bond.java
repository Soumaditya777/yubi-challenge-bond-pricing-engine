package com.yubi.fixedincome.domain.bond;

import com.yubi.fixedincome.domain.conventions.BusinessDayConvention;
import com.yubi.fixedincome.domain.conventions.CompoundingConvention;
import com.yubi.fixedincome.domain.conventions.CouponFrequency;
import com.yubi.fixedincome.domain.conventions.DayCountConvention;
import com.yubi.fixedincome.domain.conventions.PrincipalRepaymentStructure;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Immutable domain representation of a fixed-income bond term sheet.
 * <p>
 * All structural invariants are validated on construction; invalid term sheets
 * are rejected immediately with {@link InvalidBondException}.
 */
public final class Bond {

    private final String bondId;
    private final BigDecimal faceValue;
    private final BigDecimal couponRate;
    private final LocalDate issueDate;
    private final LocalDate settlementDate;
    private final LocalDate maturityDate;
    private final CouponFrequency couponFrequency;
    private final DayCountConvention dayCountConvention;
    private final CompoundingConvention compoundingConvention;
    private final String currency;
    private final PrincipalRepaymentStructure principalRepaymentStructure;
    private final BusinessDayConvention businessDayConvention;
    private final LocalDate firstCouponDate;
    private final LocalDate penultimateCouponDate;
    private final boolean endOfMonth;

    private Bond(Builder builder) {
        this.bondId = builder.bondId;
        this.faceValue = builder.faceValue;
        this.couponRate = builder.couponRate;
        this.issueDate = builder.issueDate;
        this.settlementDate = builder.settlementDate;
        this.maturityDate = builder.maturityDate;
        this.couponFrequency = builder.couponFrequency;
        this.dayCountConvention = builder.dayCountConvention;
        this.compoundingConvention = builder.compoundingConvention;
        this.currency = builder.currency;
        this.principalRepaymentStructure = builder.principalRepaymentStructure;
        this.businessDayConvention = builder.businessDayConvention;
        this.firstCouponDate = builder.firstCouponDate;
        this.penultimateCouponDate = builder.penultimateCouponDate;
        this.endOfMonth = builder.endOfMonth;
        validate();
    }

    private void validate() {
        if (faceValue == null || faceValue.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidBondException("faceValue must be strictly positive");
        }
        if (couponRate == null || couponRate.compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidBondException("couponRate must be non-negative");
        }
        if (couponFrequency == null) {
            throw new InvalidBondException("couponFrequency must not be null");
        }
        if (couponFrequency.isZeroCoupon() && couponRate.compareTo(BigDecimal.ZERO) != 0) {
            throw new InvalidBondException("ZERO_COUPON bond must have couponRate == 0");
        }
        if (issueDate == null || settlementDate == null || maturityDate == null) {
            throw new InvalidBondException("issueDate, settlementDate, and maturityDate must not be null");
        }
        if (!maturityDate.isAfter(issueDate)) {
            throw new InvalidBondException("maturityDate must be strictly after issueDate");
        }
        if (settlementDate.isBefore(issueDate)) {
            throw new InvalidBondException("settlementDate must not be before issueDate");
        }
        if (!settlementDate.isBefore(maturityDate)) {
            throw new InvalidBondException("settlementDate must be strictly before maturityDate");
        }
        if (dayCountConvention == null) {
            throw new InvalidBondException("dayCountConvention must not be null");
        }
        if (compoundingConvention == null) {
            throw new InvalidBondException("compoundingConvention must not be null");
        }
        if (currency == null || !currency.matches("^[A-Z]{3}$")) {
            throw new InvalidBondException("currency must be a 3-letter uppercase ISO code");
        }
        if (principalRepaymentStructure == null) {
            throw new InvalidBondException("principalRepaymentStructure must not be null");
        }
        if (businessDayConvention == null) {
            throw new InvalidBondException("businessDayConvention must not be null");
        }
        if (firstCouponDate != null) {
            if (couponFrequency.isZeroCoupon()) {
                throw new InvalidBondException("firstCouponDate is not applicable to ZERO_COUPON bonds");
            }
            if (!firstCouponDate.isAfter(issueDate) || !firstCouponDate.isBefore(maturityDate)) {
                throw new InvalidBondException("firstCouponDate must lie strictly between issueDate and maturityDate");
            }
        }
        if (penultimateCouponDate != null) {
            if (couponFrequency.isZeroCoupon()) {
                throw new InvalidBondException("penultimateCouponDate is not applicable to ZERO_COUPON bonds");
            }
            if (!penultimateCouponDate.isAfter(issueDate) || !penultimateCouponDate.isBefore(maturityDate)) {
                throw new InvalidBondException(
                        "penultimateCouponDate must lie strictly between issueDate and maturityDate");
            }
            if (firstCouponDate != null && penultimateCouponDate.isBefore(firstCouponDate)) {
                throw new InvalidBondException("penultimateCouponDate must not precede firstCouponDate");
            }
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getBondId() {
        return bondId;
    }

    public BigDecimal getFaceValue() {
        return faceValue;
    }

    public BigDecimal getCouponRate() {
        return couponRate;
    }

    public LocalDate getIssueDate() {
        return issueDate;
    }

    public LocalDate getSettlementDate() {
        return settlementDate;
    }

    public LocalDate getMaturityDate() {
        return maturityDate;
    }

    public CouponFrequency getCouponFrequency() {
        return couponFrequency;
    }

    public DayCountConvention getDayCountConvention() {
        return dayCountConvention;
    }

    public CompoundingConvention getCompoundingConvention() {
        return compoundingConvention;
    }

    public String getCurrency() {
        return currency;
    }

    public PrincipalRepaymentStructure getPrincipalRepaymentStructure() {
        return principalRepaymentStructure;
    }

    public BusinessDayConvention getBusinessDayConvention() {
        return businessDayConvention;
    }

    public LocalDate getFirstCouponDate() {
        return firstCouponDate;
    }

    public LocalDate getPenultimateCouponDate() {
        return penultimateCouponDate;
    }

    public boolean isEndOfMonth() {
        return endOfMonth;
    }

    /**
     * Effective compounding periods per year (uses 2 for zero-coupon bonds under PERIODIC compounding).
     */
    public int getEffectiveCompoundingFrequency() {
        return couponFrequency.isZeroCoupon() ? 2 : couponFrequency.getPeriodsPerYear();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Bond bond)) return false;
        return endOfMonth == bond.endOfMonth
                && Objects.equals(bondId, bond.bondId)
                && Objects.equals(faceValue, bond.faceValue)
                && Objects.equals(couponRate, bond.couponRate)
                && Objects.equals(issueDate, bond.issueDate)
                && Objects.equals(settlementDate, bond.settlementDate)
                && Objects.equals(maturityDate, bond.maturityDate)
                && couponFrequency == bond.couponFrequency
                && dayCountConvention == bond.dayCountConvention
                && compoundingConvention == bond.compoundingConvention
                && Objects.equals(currency, bond.currency)
                && principalRepaymentStructure == bond.principalRepaymentStructure
                && businessDayConvention == bond.businessDayConvention
                && Objects.equals(firstCouponDate, bond.firstCouponDate)
                && Objects.equals(penultimateCouponDate, bond.penultimateCouponDate);
    }

    @Override
    public int hashCode() {
        return Objects.hash(bondId, faceValue, couponRate, issueDate, settlementDate, maturityDate,
                couponFrequency, dayCountConvention, compoundingConvention, currency,
                principalRepaymentStructure, businessDayConvention, firstCouponDate,
                penultimateCouponDate, endOfMonth);
    }

    public static final class Builder {
        private String bondId;
        private BigDecimal faceValue;
        private BigDecimal couponRate = BigDecimal.ZERO;
        private LocalDate issueDate;
        private LocalDate settlementDate;
        private LocalDate maturityDate;
        private CouponFrequency couponFrequency;
        private DayCountConvention dayCountConvention;
        private CompoundingConvention compoundingConvention = CompoundingConvention.PERIODIC;
        private String currency = "USD";
        private PrincipalRepaymentStructure principalRepaymentStructure = PrincipalRepaymentStructure.BULLET;
        private BusinessDayConvention businessDayConvention = BusinessDayConvention.NONE;
        private LocalDate firstCouponDate;
        private LocalDate penultimateCouponDate;
        private boolean endOfMonth;

        public Builder bondId(String bondId) {
            this.bondId = bondId;
            return this;
        }

        public Builder faceValue(BigDecimal faceValue) {
            this.faceValue = faceValue;
            return this;
        }

        public Builder couponRate(BigDecimal couponRate) {
            this.couponRate = couponRate;
            return this;
        }

        public Builder issueDate(LocalDate issueDate) {
            this.issueDate = issueDate;
            return this;
        }

        public Builder settlementDate(LocalDate settlementDate) {
            this.settlementDate = settlementDate;
            return this;
        }

        public Builder maturityDate(LocalDate maturityDate) {
            this.maturityDate = maturityDate;
            return this;
        }

        public Builder couponFrequency(CouponFrequency couponFrequency) {
            this.couponFrequency = couponFrequency;
            return this;
        }

        public Builder dayCountConvention(DayCountConvention dayCountConvention) {
            this.dayCountConvention = dayCountConvention;
            return this;
        }

        public Builder compoundingConvention(CompoundingConvention compoundingConvention) {
            this.compoundingConvention = compoundingConvention;
            return this;
        }

        public Builder currency(String currency) {
            this.currency = currency;
            return this;
        }

        public Builder principalRepaymentStructure(PrincipalRepaymentStructure principalRepaymentStructure) {
            this.principalRepaymentStructure = principalRepaymentStructure;
            return this;
        }

        public Builder businessDayConvention(BusinessDayConvention businessDayConvention) {
            this.businessDayConvention = businessDayConvention;
            return this;
        }

        public Builder firstCouponDate(LocalDate firstCouponDate) {
            this.firstCouponDate = firstCouponDate;
            return this;
        }

        public Builder penultimateCouponDate(LocalDate penultimateCouponDate) {
            this.penultimateCouponDate = penultimateCouponDate;
            return this;
        }

        public Builder endOfMonth(boolean endOfMonth) {
            this.endOfMonth = endOfMonth;
            return this;
        }

        public Bond build() {
            return new Bond(this);
        }
    }
}
