package com.yubi.fixedincome.infrastructure.marketdata;

import com.yubi.fixedincome.domain.market.BenchmarkYieldCurve;
import com.yubi.fixedincome.domain.market.MarketDataException;
import com.yubi.fixedincome.domain.market.MarketDataOrigin;
import com.yubi.fixedincome.domain.market.MarketDataSnapshot;
import com.yubi.fixedincome.domain.market.YieldCurvePoint;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe, versioned in-memory market-data snapshot store pre-seeded with
 * clearly tagged {@link MarketDataOrigin#SIMULATED} benchmark curves for local evaluation.
 */
@Repository
public class InMemoryMarketDataRepository implements MarketDataSnapshotProvider {

    private final ConcurrentHashMap<String, ConcurrentHashMap<Long, MarketDataSnapshot>> store =
            new ConcurrentHashMap<>();

    public InMemoryMarketDataRepository() {
        seedSimulatedSnapshots();
    }

    private void seedSimulatedSnapshots() {
        BenchmarkYieldCurve inrGsecCurve = new BenchmarkYieldCurve(
                "INR-GSEC-BENCHMARK",
                "INR",
                List.of(
                        new YieldCurvePoint(new BigDecimal("1"), new BigDecimal("0.0665")),
                        new YieldCurvePoint(new BigDecimal("3"), new BigDecimal("0.0680")),
                        new YieldCurvePoint(new BigDecimal("5"), new BigDecimal("0.0695")),
                        new YieldCurvePoint(new BigDecimal("10"), new BigDecimal("0.0710")),
                        new YieldCurvePoint(new BigDecimal("30"), new BigDecimal("0.0725"))
                )
        );

        BenchmarkYieldCurve usdTreasuryCurve = new BenchmarkYieldCurve(
                "USD-UST-BENCHMARK",
                "USD",
                List.of(
                        new YieldCurvePoint(new BigDecimal("1"), new BigDecimal("0.0440")),
                        new YieldCurvePoint(new BigDecimal("2"), new BigDecimal("0.0425")),
                        new YieldCurvePoint(new BigDecimal("5"), new BigDecimal("0.0415")),
                        new YieldCurvePoint(new BigDecimal("10"), new BigDecimal("0.0430")),
                        new YieldCurvePoint(new BigDecimal("30"), new BigDecimal("0.0455"))
                )
        );

        MarketDataSnapshot simSnapshot = new MarketDataSnapshot(
                "SIM-EOD-DEFAULT",
                1L,
                "YUBI-SIMULATED-FEED",
                MarketDataOrigin.SIMULATED,
                Instant.now(),
                Map.of(
                        "IN-GSEC-2034", new BigDecimal("0.0695"),
                        "US-UST-2030", new BigDecimal("0.0425"),
                        "CORP-AAA-2029", new BigDecimal("0.0785"),
                        "ZERO-CPN-2028", new BigDecimal("0.0650")
                ),
                Map.of(
                        "INR-GSEC-BENCHMARK", inrGsecCurve,
                        "USD-UST-BENCHMARK", usdTreasuryCurve
                )
        );
        saveSnapshot(simSnapshot);
    }

    @Override
    public MarketDataSnapshot getSnapshot(String snapshotId, Long version) {
        if (snapshotId == null || snapshotId.isBlank()) {
            throw new MarketDataException("snapshotId must not be blank");
        }
        if (version == null) {
            return getLatestSnapshot(snapshotId);
        }
        ConcurrentHashMap<Long, MarketDataSnapshot> versions = store.get(snapshotId);
        if (versions == null || !versions.containsKey(version)) {
            throw new MarketDataException(
                    "Market data snapshot not found: snapshotId=" + snapshotId + ", version=" + version);
        }
        return versions.get(version);
    }

    @Override
    public MarketDataSnapshot getLatestSnapshot(String snapshotId) {
        if (snapshotId == null || snapshotId.isBlank()) {
            throw new MarketDataException("snapshotId must not be blank");
        }
        ConcurrentHashMap<Long, MarketDataSnapshot> versions = store.get(snapshotId);
        if (versions == null || versions.isEmpty()) {
            throw new MarketDataException("Market data snapshot not found: snapshotId=" + snapshotId);
        }
        return versions.entrySet().stream()
                .max(Map.Entry.comparingByKey(Comparator.naturalOrder()))
                .map(Map.Entry::getValue)
                .orElseThrow(() -> new MarketDataException("Market data snapshot not found: " + snapshotId));
    }

    @Override
    public void saveSnapshot(MarketDataSnapshot snapshot) {
        store.computeIfAbsent(snapshot.getSnapshotId(), k -> new ConcurrentHashMap<>())
                .put(snapshot.getVersion(), snapshot);
    }
}
