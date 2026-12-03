package com.yubi.fixedincome.domain.conventions;

/**
 * Business-day adjustment conventions for coupon and principal payment dates.
 */
public enum BusinessDayConvention {
    /**
     * No adjustment applied to scheduled dates.
     */
    NONE,

    /**
     * Move forward to the next business day.
     */
    FOLLOWING,

    /**
     * Move forward to the next business day unless it crosses into the next calendar month,
     * in which case move backward to the preceding business day.
     */
    MODIFIED_FOLLOWING,

    /**
     * Move backward to the preceding business day.
     */
    PRECEDING
}
