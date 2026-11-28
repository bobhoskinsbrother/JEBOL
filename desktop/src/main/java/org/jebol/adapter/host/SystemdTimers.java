package org.jebol.adapter.host;

import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Timing;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class SystemdTimers {

    private static final String PREFIX = "jebol-";
    private static final DateTimeFormatter MOMENT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Map<Timing.Unit, String> SPELLED = Map.of(
            Timing.Unit.SECONDS, "s", Timing.Unit.MINUTES, "min", Timing.Unit.HOURS, "h",
            Timing.Unit.DAYS, "d", Timing.Unit.WEEKS, "w");
    private static final Map<Timing.Unit, Duration> LENGTHS = Map.of(
            Timing.Unit.SECONDS, Duration.ofSeconds(1), Timing.Unit.MINUTES, Duration.ofMinutes(1),
            Timing.Unit.HOURS, Duration.ofHours(1), Timing.Unit.DAYS, Duration.ofDays(1),
            Timing.Unit.WEEKS, Duration.ofDays(7));

    private final String identity;
    private final Path launcher;

    public SystemdTimers(String identity, Path launcher) {
        this.identity = identity;
        this.launcher = launcher;
    }

    public String identity() {
        return identity;
    }

    public String unitName(String name) {
        return PREFIX + identity + "-" + name;
    }

    public String serviceFor(Firing firing) {
        return """
                [Unit]
                Description=%s: %s

                [Service]
                Type=oneshot
                ExecStart="%s" --fired %s %s
                """.formatted(identity, firing.name(), launcher,
                firing.kind().name().toLowerCase(Locale.ROOT), firing.name());
    }

    public String timerFor(Firing firing, LocalDateTime now) {
        return """
                [Unit]
                Description=%s: %s
                X-Jebol-Kind=%s
                X-Jebol-Timing=%s
                X-Jebol-Script=%s

                [Timer]
                %s
                [Install]
                WantedBy=timers.target
                """.formatted(identity, firing.name(), firing.kind().name(), TimingText.write(firing.timing()),
                firing.script(), triggerFor(firing, now));
    }

    private static String triggerFor(Firing firing, LocalDateTime now) {
        return switch (firing.timing()) {
            case Timing.Every(int count, Timing.Unit unit) -> """
                    OnActiveSec=%1$s
                    OnUnitActiveSec=%1$s
                    """.formatted(count + SPELLED.get(unit));
            case Timing.At(Optional<LocalDate> date, LocalTime time) ->
                    exactly(date.map(day -> day.atTime(time)).orElseGet(() -> nextAt(time, now)).format(MOMENT));
            case Timing.In(int count, Timing.Unit unit) ->
                    exactly(now.plus(LENGTHS.get(unit).multipliedBy(count)).format(MOMENT));
            case Timing.EveryDayAt(Optional<DayOfWeek> weekday, LocalTime time) -> exactly(weekday
                    .map(day -> day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " ")
                    .orElse("") + "*-*-* " + time.format(CLOCK));
        };
    }

    private static String exactly(String calendar) {
        return """
                OnCalendar=%s
                AccuracySec=1s
                """.formatted(calendar);
    }

    private static LocalDateTime nextAt(LocalTime time, LocalDateTime now) {
        LocalDateTime today = now.toLocalDate().atTime(time);
        return today.isAfter(now) ? today : today.plusDays(1);
    }

    static boolean isOneOff(Timing timing) {
        return timing instanceof Timing.At || timing instanceof Timing.In;
    }
}
