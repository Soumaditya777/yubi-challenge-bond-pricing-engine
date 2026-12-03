package com.yubi.fixedincome.domain.market;

/**
 * Thrown when a market-data snapshot exceeds its maximum allowed staleness window.
 */
public class StaleMarketDataException extends MarketDataException {

    public StaleMarketDataException(String message) {
        super(message);
    }
}
