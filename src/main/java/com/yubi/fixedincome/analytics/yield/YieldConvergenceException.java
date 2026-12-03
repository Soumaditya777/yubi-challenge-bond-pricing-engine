package com.yubi.fixedincome.analytics.yield;

/**
 * Thrown when the YTM solver cannot bracket a root or fails to converge within the
 * configured tolerance and iteration budget.
 */
public class YieldConvergenceException extends RuntimeException {

    public YieldConvergenceException(String message) {
        super(message);
    }
}
