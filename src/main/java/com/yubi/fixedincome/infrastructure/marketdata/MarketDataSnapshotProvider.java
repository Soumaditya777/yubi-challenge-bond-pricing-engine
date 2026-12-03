package com.yubi.fixedincome.infrastructure.marketdata;

import com.yubi.fixedincome.domain.market.MarketDataSnapshot;

/**
 * Abstraction for retrieving versioned market-data snapshots.
 */
public interface MarketDataSnapshotProvider {

    MarketDataSnapshot getSnapshot(String snapshotId, Long version);

    MarketDataSnapshot getLatestSnapshot(String snapshotId);

    void saveSnapshot(MarketDataSnapshot snapshot);
}
