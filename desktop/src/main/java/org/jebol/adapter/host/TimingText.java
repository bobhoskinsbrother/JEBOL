package org.jebol.adapter.host;

import org.jebol.domain.host.Timing;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

final class TimingText {

    private static final String NONE = "-";
    private static final String EVERY = "every";
    private static final String IN = "in";
    private static final String AT = "at";
    private static final String EVERY_DAY_AT = "every-day-at";

    private TimingText() {
    }

    static String write(Timing timing) {
        return switch (timing) {
            case Timing.Every(int count, Timing.Unit unit) -> String.join(" ", EVERY, String.valueOf(count), unit.name());
            case Timing.In(int count, Timing.Unit unit) -> String.join(" ", IN, String.valueOf(count), unit.name());
            case Timing.At(Optional<LocalDate> date, LocalTime time) ->
                    String.join(" ", AT, date.map(LocalDate::toString).orElse(NONE), time.toString());
            case Timing.EveryDayAt(Optional<DayOfWeek> weekday, LocalTime time) ->
                    String.join(" ", EVERY_DAY_AT, weekday.map(DayOfWeek::name).orElse(NONE), time.toString());
        };
    }

    static Timing read(String written) {
        String[] parts = written.trim().split(" ");
        return switch (parts[0]) {
            case EVERY -> new Timing.Every(Integer.parseInt(parts[1]), Timing.Unit.valueOf(parts[2]));
            case IN -> new Timing.In(Integer.parseInt(parts[1]), Timing.Unit.valueOf(parts[2]));
            case AT -> new Timing.At(optional(parts[1]).map(LocalDate::parse), LocalTime.parse(parts[2]));
            case EVERY_DAY_AT -> new Timing.EveryDayAt(optional(parts[1]).map(DayOfWeek::valueOf),
                    LocalTime.parse(parts[2]));
            default -> throw new IllegalArgumentException("not a timing JEBOL wrote: " + written);
        };
    }

    private static Optional<String> optional(String part) {
        return part.equals(NONE) ? Optional.empty() : Optional.of(part);
    }
}
