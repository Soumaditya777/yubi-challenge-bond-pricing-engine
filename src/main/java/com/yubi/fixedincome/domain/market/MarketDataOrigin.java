package com.yubi.fixedincome.domain.market;

/**
 * Explicitly distinguishes actual observed market data from simulated/synthetic data.
 */
public enum MarketDataOrigin {
    ACTUAL,
    SIMULATED
}
