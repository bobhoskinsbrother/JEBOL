package org.jebol.domain.host;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Map;
import java.util.Optional;

public sealed interface Timing permits Timing.Every, Timing.At, Timing.In, Timing.EveryDayAt {

    enum Unit {
        SECONDS,
        MINUTES,
        HOURS,
        DAYS,
        WEEKS;

        private static final Map<Unit, Duration> LENGTHS = Map.of(
                SECONDS, Duration.ofSeconds(1), MINUTES, Duration.ofMinutes(1), HOURS, Duration.ofHours(1),
                DAYS, Duration.ofDays(1), WEEKS, Duration.ofDays(7));

        public Duration times(int count) {
            return LENGTHS.get(this).multipliedBy(count);
        }
    }

    LocalDateTime nextFiringAfter(LocalDateTime now);

    default boolean isOneOff() {
        return false;
    }

    record Every(int count, Unit unit) implements Timing {

        @Override
        public LocalDateTime nextFiringAfter(LocalDateTime now) {
            return now.plus(unit.times(count));
        }
    }

    record At(Optional<LocalDate> date, LocalTime time) implements Timing {

        @Override
        public LocalDateTime nextFiringAfter(LocalDateTime now) {
            return date.map(day -> day.atTime(time)).orElseGet(() -> {
                LocalDateTime today = now.toLocalDate().atTime(time);
                return today.isAfter(now) ? today : today.plusDays(1);
            });
        }

        @Override
        public boolean isOneOff() {
            return true;
        }
    }

    record In(int count, Unit unit) implements Timing {

        @Override
        public LocalDateTime nextFiringAfter(LocalDateTime now) {
            return now.plus(unit.times(count));
        }

        @Override
        public boolean isOneOff() {
            return true;
        }
    }

    record EveryDayAt(Optional<DayOfWeek> weekday, LocalTime time) implements Timing {

        @Override
        public LocalDateTime nextFiringAfter(LocalDateTime now) {
            LocalDateTime today = now.toLocalDate().atTime(time);
            if (weekday.isEmpty()) {
                return today.isAfter(now) ? today : today.plusDays(1);
            }
            LocalDateTime onTheDay = today.with(TemporalAdjusters.nextOrSame(weekday.get()));
            return onTheDay.isAfter(now) ? onTheDay : onTheDay.plusWeeks(1);
        }
    }

    String NONE = "-";
    String EVERY = "every";
    String IN = "in";
    String AT = "at";
    String EVERY_DAY_AT = "every-day-at";

    static String write(Timing timing) {
        return switch (timing) {
            case Every(int count, Unit unit) -> String.join(" ", EVERY, String.valueOf(count), unit.name());
            case In(int count, Unit unit) -> String.join(" ", IN, String.valueOf(count), unit.name());
            case At(Optional<LocalDate> date, LocalTime time) ->
                    String.join(" ", AT, date.map(LocalDate::toString).orElse(NONE), time.toString());
            case EveryDayAt(Optional<DayOfWeek> weekday, LocalTime time) ->
                    String.join(" ", EVERY_DAY_AT, weekday.map(DayOfWeek::name).orElse(NONE), time.toString());
        };
    }

    static Timing read(String written) {
        String[] parts = written.trim().split(" ");
        return switch (parts[0]) {
            case EVERY -> new Every(Integer.parseInt(parts[1]), Unit.valueOf(parts[2]));
            case IN -> new In(Integer.parseInt(parts[1]), Unit.valueOf(parts[2]));
            case AT -> new At(part(parts[1]).map(LocalDate::parse), LocalTime.parse(parts[2]));
            case EVERY_DAY_AT -> new EveryDayAt(part(parts[1]).map(DayOfWeek::valueOf), LocalTime.parse(parts[2]));
            default -> throw new IllegalArgumentException("not a timing JEBOL wrote: " + written);
        };
    }

    private static Optional<String> part(String written) {
        return written.equals(NONE) ? Optional.empty() : Optional.of(written);
    }
}
