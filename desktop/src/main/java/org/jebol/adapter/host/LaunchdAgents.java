package org.jebol.adapter.host;

import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Timing;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.Locale;

public final class LaunchdAgents {

    private static final int SUNDAY_IS_ZERO = 7;

    private final String identity;
    private final Path launcher;

    public LaunchdAgents(String identity, Path launcher) {
        this.identity = identity;
        this.launcher = launcher;
    }

    public String label(String name) {
        return "jebol." + identity + "." + name;
    }

    public String plistFor(Firing firing, LocalDateTime now) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                <plist version="1.0">
                <dict>
                <key>Label</key><string>%s</string>
                <key>ProgramArguments</key><array><string>%s</string><string>--fired</string><string>%s</string><string>%s</string></array>
                %s
                </dict>
                </plist>
                """.formatted(label(firing.name()), launcher, firing.kind().name().toLowerCase(Locale.ROOT),
                firing.name(), triggerFor(firing.timing(), now));
    }

    private static String triggerFor(Timing timing, LocalDateTime now) {
        return switch (timing) {
            case Timing.Every every ->
                    "<key>StartInterval</key><integer>" + every.unit().times(every.count()).toSeconds() + "</integer>";
            case Timing.At _, Timing.In _ -> {
                LocalDateTime at = timing.nextFiringAfter(now);
                yield calendar("<key>Month</key><integer>" + at.getMonthValue() + "</integer>"
                        + "<key>Day</key><integer>" + at.getDayOfMonth() + "</integer>"
                        + clock(at.getHour(), at.getMinute()));
            }
            case Timing.EveryDayAt daily -> calendar(daily.weekday().map(LaunchdAgents::weekday).orElse("")
                    + clock(daily.time().getHour(), daily.time().getMinute()));
        };
    }

    private static String weekday(DayOfWeek day) {
        return "<key>Weekday</key><integer>" + (day.getValue() % SUNDAY_IS_ZERO) + "</integer>";
    }

    private static String clock(int hour, int minute) {
        return "<key>Hour</key><integer>" + hour + "</integer><key>Minute</key><integer>" + minute + "</integer>";
    }

    private static String calendar(String keys) {
        return "<key>StartCalendarInterval</key><dict>" + keys + "</dict>";
    }
}
