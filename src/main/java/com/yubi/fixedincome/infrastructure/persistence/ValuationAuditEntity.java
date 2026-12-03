package com.yubi.fixedincome.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Persistent audit record for deterministic valuation replay.
 */
@Entity
@Table(
        name = "valuation_audit",
        indexes = {
                @Index(name = "idx_valuation_bond_id", columnList = "bond_id"),
                @Index(name = "idx_valuation_evaluated_at", columnList = "evaluated_at")
        }
)
public class ValuationAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "bond_id", length = 64)
    private String bondId;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "market_yield", nullable = false, precision = 19, scale = 10)
    private BigDecimal marketYield;

    @Column(name = "dirty_price", nullable = false, precision = 24, scale = 8)
    private BigDecimal dirtyPrice;

    @Column(name = "accrued_interest", nullable = false, precision = 24, scale = 8)
    private BigDecimal accruedInterest;

    @Column(name = "clean_price", nullable = false, precision = 24, scale = 8)
    private BigDecimal cleanPrice;

    @Column(name = "snapshot_id", length = 64)
    private String snapshotId;

    @Column(name = "snapshot_version")
    private Long snapshotVersion;

    @Column(name = "evaluated_at", nullable = false)
    private Instant evaluatedAt;

    protected ValuationAuditEntity() {
    }

    public ValuationAuditEntity(String bondId,
                                String currency,
                                BigDecimal marketYield,
                                BigDecimal dirtyPrice,
                                BigDecimal accruedInterest,
                                BigDecimal cleanPrice,
                                String snapshotId,
                                Long snapshotVersion,
                                Instant evaluatedAt) {
        this.bondId = bondId;
        this.currency = currency;
        this.marketYield = marketYield;
        this.dirtyPrice = dirtyPrice;
        this.accruedInterest = accruedInterest;
        this.cleanPrice = cleanPrice;
        this.snapshotId = snapshotId;
        this.snapshotVersion = snapshotVersion;
        this.evaluatedAt = evaluatedAt;
    }

    public Long getId() {
        return id;
    }

    public String getBondId() {
        return bondId;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getMarketYield() {
        return marketYield;
    }

    public BigDecimal getDirtyPrice() {
        return dirtyPrice;
    }

    public BigDecimal getAccruedInterest() {
        return accruedInterest;
    }

    public BigDecimal getCleanPrice() {
        return cleanPrice;
    }

    public String getSnapshotId() {
        return snapshotId;
    }

    public Long getSnapshotVersion() {
        return snapshotVersion;
    }

    public Instant getEvaluatedAt() {
        return evaluatedAt;
    }
}
