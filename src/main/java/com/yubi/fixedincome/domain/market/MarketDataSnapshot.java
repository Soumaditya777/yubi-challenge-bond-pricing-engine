package com.yubi.fixedincome.domain.market;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable, versioned market-data snapshot supporting deterministic pricing replay
 * and explicit staleness verification.
 */
public final class MarketDataSnapshot {

    private final String snapshotId;
    private final long version;
    private final String sourceId;
    private final MarketDataOrigin origin;
    private final Instant observationTimestamp;
    private final Map<String, BigDecimal> instrumentYields;
    private final Map<String, BenchmarkYieldCurve> yieldCurves;

    public MarketDataSnapshot(String snapshotId,
                              long version,
                              String sourceId,
                              MarketDataOrigin origin,
                              Instant observationTimestamp,
                              Map<String, BigDecimal> instrumentYields,
                              Map<String, BenchmarkYieldCurve> yieldCurves) {
        if (snapshotId == null || snapshotId.isBlank()) {
            throw new MarketDataException("snapshotId must not be blank");
        }
        if (version <= 0) {
            throw new MarketDataException("version must be positive");
        }
        if (sourceId == null || sourceId.isBlank()) {
            throw new MarketDataException("sourceId must not be blank");
        }
        Objects.requireNonNull(origin, "origin must not be null");
        Objects.requireNonNull(observationTimestamp, "observationTimestamp must not be null");

        this.snapshotId = snapshotId;
        this.version = version;
        this.sourceId = sourceId;
        this.origin = origin;
        this.observationTimestamp = observationTimestamp;
        this.instrumentYields = instrumentYields == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new HashMap<>(instrumentYields));
        this.yieldCurves = yieldCurves == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new HashMap<>(yieldCurves));
    }

    /**
     * Validates that the snapshot is not stale relative to {@code evaluationTime}.
     */
    public void verifyFreshness(Instant evaluationTime, Duration maxAge) {
        Objects.requireNonNull(evaluationTime, "evaluationTime must not be null");
        Objects.requireNonNull(maxAge, "maxAge must not be null");
        if (observationTimestamp.isAfter(evaluationTime)) {
            throw new StaleMarketDataException(
                    "Snapshot observationTimestamp (" + observationTimestamp
                            + ") is in the future relative to evaluationTime (" + evaluationTime + ")");
        }
        Duration age = Duration.between(observationTimestamp, evaluationTime);
        if (age.compareTo(maxAge) > 0) {
            throw new StaleMarketDataException(
                    "Market data snapshot " + snapshotId + " v" + version
                            + " is stale: age=" + age + " exceeds maxAge=" + maxAge);
        }
    }

    public BigDecimal requireInstrumentYield(String instrumentId) {
        BigDecimal yield = instrumentYields.get(instrumentId);
        if (yield == null) {
            throw new MarketDataException(
                    "Missing market yield for instrument '" + instrumentId
                            + "' in snapshot " + snapshotId + " v" + version);
        }
        return yield;
    }

    public Optional<BenchmarkYieldCurve> getYieldCurve(String curveId) {
        return Optional.ofNullable(yieldCurves.get(curveId));
    }

    public String getSnapshotId() {
        return snapshotId;
    }

    public long getVersion() {
        return version;
    }

    public String getSourceId() {
        return sourceId;
    }

    public MarketDataOrigin getOrigin() {
        return origin;
    }

    public Instant getObservationTimestamp() {
        return observationTimestamp;
    }

    public Map<String, BigDecimal> getInstrumentYields() {
        return instrumentYields;
    }

    public Map<String, BenchmarkYieldCurve> getYieldCurves() {
        return yieldCurves;
    }
}
