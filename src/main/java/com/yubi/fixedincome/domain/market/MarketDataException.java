package com.yubi.fixedincome.domain.market;

/**
 * Thrown when market data is missing, malformed, or fails validation.
 */
public class MarketDataException extends RuntimeException {

    public MarketDataException(String message) {
        super(message);
    }
}
