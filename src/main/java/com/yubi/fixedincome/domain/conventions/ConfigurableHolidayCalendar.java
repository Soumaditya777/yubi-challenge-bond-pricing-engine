package com.yubi.fixedincome.domain.conventions;

import java.time.LocalDate;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Thread-safe, immutable holiday calendar backed by an explicit set of market holidays.
 */
public final class ConfigurableHolidayCalendar implements HolidayCalendar {

    private final Set<LocalDate> holidays;

    public ConfigurableHolidayCalendar(Set<LocalDate> holidays) {
        Objects.requireNonNull(holidays, "holidays must not be null");
        this.holidays = Collections.unmodifiableSet(new HashSet<>(holidays));
    }

    @Override
    public boolean isHoliday(LocalDate date) {
        return holidays.contains(date);
    }

    public Set<LocalDate> getHolidays() {
        return holidays;
    }
}
