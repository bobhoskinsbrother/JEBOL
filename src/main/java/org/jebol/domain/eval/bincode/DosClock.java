package org.jebol.domain.eval.bincode;

import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.TimeValue;
import org.jebol.domain.value.Value;

final class DosClock {

    private static final BincodeNumber PACKED = new BincodeNumber(2, false, true);

    private static final int FIRST_YEAR = 1980;
    private static final int YEAR_SHIFT = 9;
    private static final int YEAR_BITS = 0x7F;
    private static final int MONTH_SHIFT = 5;
    private static final int MONTH_BITS = 0x0F;
    private static final int DAY_BITS = 0x1F;
    private static final int HOUR_SHIFT = 11;
    private static final int HOUR_BITS = 0x1F;
    private static final int MINUTE_SHIFT = 5;
    private static final int MINUTE_BITS = 0x3F;
    private static final int SECOND_PAIR_BITS = 0x1F;
    private static final int SECONDS_HOUR = 3600;
    private static final int SECONDS_MINUTE = 60;

    private DosClock() {
    }

    static byte[] writeTime(Value given) {
        long seconds = secondsIn(given);
        long hour = seconds / SECONDS_HOUR & HOUR_BITS;
        long afterHour = seconds - SECONDS_HOUR * hour;
        long minute = afterHour / SECONDS_MINUTE & MINUTE_BITS;
        long afterMinute = afterHour - SECONDS_MINUTE * minute;
        long secondPair = Integer.toUnsignedLong((int) afterMinute) / 2 & SECOND_PAIR_BITS;
        return PACKED.write(hour << HOUR_SHIFT | minute << MINUTE_SHIFT | secondPair);
    }

    private static long secondsIn(Value given) {
        long nanoseconds = given instanceof TimeValue(long clock)
                ? clock
                : ((DateValue) given).asStoredInUtc().timeOfDay().map(TimeValue::nanoseconds).orElse(0L);
        return nanoseconds / TimeValue.NANOSECONDS_PER_SECOND;
    }

    static byte[] writeDate(DateValue given) {
        DateValue day = given.asStoredInUtc();
        return PACKED.write((long) (day.year() - FIRST_YEAR & YEAR_BITS) << YEAR_SHIFT
                | (long) day.month() << MONTH_SHIFT
                | day.day());
    }

    static TimeValue readTime(byte[] octets) {
        long packed = PACKED.read(octets);
        return TimeValue.ofNanoseconds(TimeValue.NANOSECONDS_PER_SECOND
                * ((packed >> HOUR_SHIFT & HOUR_BITS) * SECONDS_HOUR
                + (packed >> MINUTE_SHIFT & MINUTE_BITS) * SECONDS_MINUTE
                + (packed & SECOND_PAIR_BITS) * 2));
    }

    static Value readDate(byte[] octets) {
        long packed = PACKED.read(octets);
        int year = (int) (packed >> YEAR_SHIFT & YEAR_BITS) + FIRST_YEAR;
        int month = (int) (packed >> MONTH_SHIFT & MONTH_BITS);
        int day = (int) (packed & DAY_BITS);
        return DateValue.isInCalendar(year, month, day) ? DateValue.of(year, month, day) : NoneValue.none();
    }

    static Value readDateTime(byte[] octets) {
        return readDate(new byte[] {octets[2], octets[3]}) instanceof DateValue day
                ? DateValue.of(day.year(), day.month(), day.day(), readTime(octets))
                : NoneValue.none();
    }
}
