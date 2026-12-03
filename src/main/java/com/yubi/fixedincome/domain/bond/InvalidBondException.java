package com.yubi.fixedincome.domain.bond;

/**
 * Thrown when bond term-sheet parameters violate financial or structural invariants.
 */
public class InvalidBondException extends IllegalArgumentException {

    public InvalidBondException(String message) {
        super(message);
    }
}
