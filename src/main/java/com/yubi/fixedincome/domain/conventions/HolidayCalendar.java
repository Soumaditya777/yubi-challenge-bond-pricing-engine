package com.yubi.fixedincome.domain.conventions;

import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * Business-day calendar abstraction for adjusting scheduled payment dates.
 */
public interface HolidayCalendar {

    boolean isHoliday(LocalDate date);

    default boolean isBusinessDay(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        return dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY && !isHoliday(date);
    }

    /**
     * Adjusts a date according to the given {@link BusinessDayConvention}.
     */
    default LocalDate adjust(LocalDate date, BusinessDayConvention convention) {
        if (convention == null || convention == BusinessDayConvention.NONE || isBusinessDay(date)) {
            return date;
        }
        return switch (convention) {
            case NONE -> date;
            case FOLLOWING -> nextBusinessDay(date);
            case PRECEDING -> previousBusinessDay(date);
            case MODIFIED_FOLLOWING -> {
                LocalDate adjusted = nextBusinessDay(date);
                yield adjusted.getMonthValue() == date.getMonthValue()
                        ? adjusted
                        : previousBusinessDay(date);
            }
        };
    }

    private LocalDate nextBusinessDay(LocalDate date) {
        LocalDate current = date;
        while (!isBusinessDay(current)) {
            current = current.plusDays(1);
        }
        return current;
    }

    private LocalDate previousBusinessDay(LocalDate date) {
        LocalDate current = date;
        while (!isBusinessDay(current)) {
            current = current.minusDays(1);
        }
        return current;
    }
}
