package com.yubi.fixedincome.domain.pricing;

/**
 * Thrown when a yield input is mathematically invalid for the configured compounding convention
 * (e.g. {@code 1 + y / f <= 0} under periodic compounding).
 */
public class InvalidYieldException extends IllegalArgumentException {

    public InvalidYieldException(String message) {
        super(message);
    }
}
