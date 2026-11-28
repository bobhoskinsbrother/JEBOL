package org.jebol.domain.eval.natives;

import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Timing;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.TimeValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

final class TimingDialect {

    private static final Map<String, Timing.Unit> UNITS = Map.ofEntries(
            Map.entry("s", Timing.Unit.SECONDS), Map.entry("sec", Timing.Unit.SECONDS),
            Map.entry("second", Timing.Unit.SECONDS), Map.entry("seconds", Timing.Unit.SECONDS),
            Map.entry("mn", Timing.Unit.MINUTES), Map.entry("minute", Timing.Unit.MINUTES),
            Map.entry("minutes", Timing.Unit.MINUTES),
            Map.entry("h", Timing.Unit.HOURS), Map.entry("hour", Timing.Unit.HOURS),
            Map.entry("hours", Timing.Unit.HOURS),
            Map.entry("d", Timing.Unit.DAYS), Map.entry("day", Timing.Unit.DAYS),
            Map.entry("days", Timing.Unit.DAYS),
            Map.entry("w", Timing.Unit.WEEKS), Map.entry("week", Timing.Unit.WEEKS),
            Map.entry("weeks", Timing.Unit.WEEKS));
    private static final String EVERY = "every";
    private static final String AT = "at";
    private static final String IN = "in";
    private static final String EVERY_DAY = "day";
    private static final int SHORT_WEEKDAY = 3;
    private static final long NANOSECONDS_IN_DAY = Duration.ofDays(1).toNanos();

    private final List<Value> written;
    private int at;

    private TimingDialect(AnyBlockValue block) {
        this.written = new ArrayList<>(block.remaining());
    }

    static Timing read(Firing.Kind kind, AnyBlockValue block) {
        TimingDialect dialect = new TimingDialect(block);
        Timing read = kind == Firing.Kind.JOB ? dialect.readJob() : dialect.readAlarm();
        dialect.requireEnd();
        return read;
    }

    static AnyBlockValue write(Timing timing) {
        List<Value> words = switch (timing) {
            case Timing.Every(int count, Timing.Unit unit) ->
                    List.of(WordValue.of(EVERY), IntegerValue.of(count), unitWord(unit));
            case Timing.In(int count, Timing.Unit unit) ->
                    List.of(WordValue.of(IN), IntegerValue.of(count), unitWord(unit));
            case Timing.At(Optional<LocalDate> date, LocalTime time) ->
                    List.of(WordValue.of(AT), date.<Value>map(day -> DateValue.of(day.getYear(),
                            day.getMonthValue(), day.getDayOfMonth(), timeValue(time))).orElse(timeValue(time)));
            case Timing.EveryDayAt(Optional<DayOfWeek> weekday, LocalTime time) ->
                    List.of(WordValue.of(EVERY),
                            WordValue.of(weekday.map(day -> day.name().toLowerCase(Locale.ROOT)).orElse(EVERY_DAY)),
                            WordValue.of(AT), timeValue(time));
        };
        return BlockValue.of(new ArrayList<>(words));
    }

    private Timing readJob() {
        requireEvery();
        int count = readCount();
        return new Timing.Every(count, readUnit());
    }

    private Timing readAlarm() {
        Value first = next();
        if (isWord(first, AT)) {
            return readMoment(next());
        }
        if (isWord(first, IN)) {
            int count = readCount();
            return new Timing.In(count, readUnit());
        }
        if (isWord(first, EVERY)) {
            Value day = next();
            Optional<DayOfWeek> weekday = readDay(day);
            if (!isWord(peek(), AT)) {
                throw refuse(day);
            }
            next();
            return new Timing.EveryDayAt(weekday, readTime(next()));
        }
        throw refuse(first);
    }

    private Timing readMoment(Value moment) {
        if (moment instanceof DateValue date && date.timeOfDay().isPresent()) {
            return new Timing.At(Optional.of(LocalDate.of(date.year(), date.month(), date.day())),
                    asLocalTime(date.timeOfDay().get()));
        }
        return new Timing.At(Optional.empty(), readTime(moment));
    }

    private Optional<DayOfWeek> readDay(Value day) {
        if (isWord(day, EVERY_DAY)) {
            return Optional.empty();
        }
        if (day instanceof AnyWordValue word) {
            String spelled = word.spelling().toLowerCase(Locale.ROOT);
            for (DayOfWeek weekday : DayOfWeek.values()) {
                String full = weekday.name().toLowerCase(Locale.ROOT);
                if (spelled.equals(full) || spelled.equals(full.substring(0, SHORT_WEEKDAY))) {
                    return Optional.of(weekday);
                }
            }
        }
        throw refuse(day);
    }

    private LocalTime readTime(Value written) {
        if (written instanceof TimeValue time) {
            return asLocalTime(time);
        }
        throw refuse(written);
    }

    private int readCount() {
        if (peek() instanceof IntegerValue(long magnitude) && magnitude > 0) {
            next();
            return Math.toIntExact(magnitude);
        }
        return 1;
    }

    private Timing.Unit readUnit() {
        Value unit = next();
        if (unit instanceof AnyWordValue word && UNITS.containsKey(word.spelling().toLowerCase(Locale.ROOT))) {
            return UNITS.get(word.spelling().toLowerCase(Locale.ROOT));
        }
        throw refuse(unit);
    }

    private void requireEvery() {
        Value found = next();
        if (!isWord(found, EVERY)) {
            throw refuse(found);
        }
    }

    private void requireEnd() {
        if (at < written.size()) {
            throw refuse(written.get(at));
        }
    }

    private Value next() {
        if (at >= written.size()) {
            throw refuse(BlockValue.of(new ArrayList<>(written)));
        }
        return written.get(at++);
    }

    private Value peek() {
        return at < written.size() ? written.get(at) : null;
    }

    private static boolean isWord(Value value, String spelling) {
        return value instanceof AnyWordValue word && word.spelling().equalsIgnoreCase(spelling);
    }

    private static Raised refuse(Value value) {
        return Raised.of(EvaluationFailure.INVALID_ARG, value);
    }

    private static LocalTime asLocalTime(TimeValue time) {
        return LocalTime.ofNanoOfDay(Math.floorMod(time.nanoseconds(), NANOSECONDS_IN_DAY));
    }

    private static TimeValue timeValue(LocalTime time) {
        return TimeValue.ofNanoseconds(time.toNanoOfDay());
    }

    private static WordValue unitWord(Timing.Unit unit) {
        return WordValue.of(unit.name().toLowerCase(Locale.ROOT));
    }
}
