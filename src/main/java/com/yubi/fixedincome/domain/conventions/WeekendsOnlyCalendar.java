package com.yubi.fixedincome.domain.conventions;

import java.time.LocalDate;

/**
 * Default holiday calendar treating only Saturdays and Sundays as non-business days.
 */
public final class WeekendsOnlyCalendar implements HolidayCalendar {

    public static final WeekendsOnlyCalendar INSTANCE = new WeekendsOnlyCalendar();

    private WeekendsOnlyCalendar() {
    }

    @Override
    public boolean isHoliday(LocalDate date) {
        return false;
    }
}
