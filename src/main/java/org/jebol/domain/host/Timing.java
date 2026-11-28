package org.jebol.domain.host;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

public sealed interface Timing permits Timing.Every, Timing.At, Timing.In, Timing.EveryDayAt {

    enum Unit {
        SECONDS,
        MINUTES,
        HOURS,
        DAYS,
        WEEKS
    }

    record Every(int count, Unit unit) implements Timing {
    }

    record At(Optional<LocalDate> date, LocalTime time) implements Timing {
    }

    record In(int count, Unit unit) implements Timing {
    }

    record EveryDayAt(Optional<DayOfWeek> weekday, LocalTime time) implements Timing {
    }
}
