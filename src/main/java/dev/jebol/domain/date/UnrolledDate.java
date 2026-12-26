package dev.jebol.domain.date;

import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.TimeValue;

import java.time.LocalDate;
import java.util.Optional;
import java.util.OptionalLong;

public record UnrolledDate(
        long year, long month, long day, OptionalLong nanoseconds, int zoneMinutes) {

    private static final int MONTHS_IN_YEAR = 12;

    private static final long FURTHEST_YEAR_DAYS_BRING_BACK = 100_000_000L;

    private static final long NANOSECONDS_IN_MINUTE = 60 * TimeValue.NANOSECONDS_PER_SECOND;

    public static UnrolledDate copyFrom(DateValue date) {
        return new UnrolledDate(date.year(), date.month(), date.day(),
                date.timeOfDay().isPresent()
                        ? OptionalLong.of(date.nanosecondsOnClock())
                        : OptionalLong.empty(),
                date.zoneMinutes().orElse(0));
    }

    public TimeValue clock() {
        return TimeValue.ofNanoseconds(nanoseconds.orElse(0));
    }

    public UnrolledDate withYear(long wanted) {
        return new UnrolledDate(wanted, month, day, nanoseconds, zoneMinutes);
    }

    public UnrolledDate withMonth(long wanted) {
        return new UnrolledDate(year, wanted, day, nanoseconds, zoneMinutes);
    }

    public UnrolledDate withDay(long wanted) {
        return new UnrolledDate(year, month, wanted, nanoseconds, zoneMinutes);
    }

    public UnrolledDate withDayOfYear(long wanted) {
        return new UnrolledDate(year, 1, wanted, nanoseconds, zoneMinutes);
    }

    public UnrolledDate withClock(long wantedNanoseconds) {
        return new UnrolledDate(year, month, day, OptionalLong.of(wantedNanoseconds), zoneMinutes);
    }

    public UnrolledDate withNoClock() {
        return new UnrolledDate(year, month, day, OptionalLong.empty(), zoneMinutes);
    }

    public UnrolledDate withZone(int wantedMinutes) {
        return new UnrolledDate(year, month, day, nanoseconds, wantedMinutes);
    }

    public DateValue roll() {
        long clock = nanoseconds.orElse(0);
        LocalDate landed = findDay(Math.floorDiv(clock, TimeValue.NANOSECONDS_PER_DAY));
        requireReachableYear(landed);
        if (nanoseconds.isEmpty() && zoneMinutes == 0) {
            return new DateValue(landed.getYear(), landed.getMonthValue(), landed.getDayOfMonth(),
                    Optional.empty(), Optional.empty());
        }
        if (nanoseconds.isEmpty()) {
            return rolledTo(landed, 0, 0);
        }
        long withinDay = Math.floorMod(clock, TimeValue.NANOSECONDS_PER_DAY);
        requireReachableYear(landed.plusDays(Math.floorDiv(
                withinDay - zoneMinutes * NANOSECONDS_IN_MINUTE, TimeValue.NANOSECONDS_PER_DAY)));
        return rolledTo(landed, withinDay, zoneMinutes);
    }

    private static DateValue rolledTo(LocalDate landed, long clock, int zone) {
        return new DateValue(landed.getYear(), landed.getMonthValue(), landed.getDayOfMonth(),
                Optional.of(TimeValue.ofNanoseconds(clock)),
                zone == 0 ? Optional.empty() : Optional.of(zone));
    }

    private LocalDate findDay(long daysFromClock) {
        long months = year * MONTHS_IN_YEAR + month - 1;
        long reachedYear = Math.floorDiv(months, MONTHS_IN_YEAR);
        if (Math.abs(reachedYear) > FURTHEST_YEAR_DAYS_BRING_BACK) {
            throw refuseYear();
        }
        return LocalDate.of((int) reachedYear, (int) Math.floorMod(months, (long) MONTHS_IN_YEAR) + 1, 1)
                .plusDays(day - 1 + daysFromClock);
    }

    private static void requireReachableYear(LocalDate day) {
        if (day.getYear() < DateValue.EARLIEST_YEAR || day.getYear() > DateValue.LATEST_YEAR) {
            throw refuseYear();
        }
    }

    private static Raised refuseYear() {
        return Raised.of(EvaluationFailure.TYPE_LIMIT, DateValue.TYPE);
    }
}
