package dev.jebol.domain.read;

import java.time.Instant;
import java.time.ZoneOffset;

record ShortYears(int currentYear) {

    private static final int CENTURY = 100;
    private static final int FURTHEST = 50;

    static ShortYears readAt(Instant moment) {
        return new ShortYears(moment.atZone(ZoneOffset.UTC).getYear());
    }

    int expand(int twoDigits) {
        int year = currentYear / CENTURY * CENTURY + twoDigits;
        if (year - currentYear > FURTHEST) {
            return year - CENTURY;
        }
        return year - currentYear < -FURTHEST ? year + CENTURY : year;
    }
}
