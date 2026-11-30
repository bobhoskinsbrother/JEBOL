package org.jebol.adapter.host;

import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Timing;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;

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
        if (firing.timing().isOneOff()) {
            return plistFiringAt(firing, now, firing.timing().nextFiringAfter(now));
        }
        return plist(firing, triggerFor(firing.timing()));
    }

    public String plistFiringAt(Firing firing, LocalDateTime now, LocalDateTime due) {
        return plist(firing, interval(Math.max(1, Duration.between(now, due).toSeconds())));
    }

    private String plist(Firing firing, String trigger) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                <plist version="1.0">
                <dict>
                <key>Label</key><string>%s</string>
                <key>ProgramArguments</key><array>%s<string>--fired</string><string>%s</string><string>%s</string></array>
                %s
                </dict>
                </plist>
                """.formatted(XmlText.escape(label(firing.name())), starter(),
                firing.kind().name().toLowerCase(Locale.ROOT), XmlText.escape(firing.name()), trigger);
    }

    private String starter() {
        return appBundle()
                .map(bundle -> "<string>/usr/bin/open</string><string>-n</string>" + stringElement(bundle)
                        + "<string>--args</string>")
                .orElseGet(() -> stringElement(launcher));
    }

    private static String stringElement(Path path) {
        return "<string>" + XmlText.escape(path.toString()) + "</string>";
    }

    private Optional<Path> appBundle() {
        Path macOs = launcher.getParent();
        Path contents = macOs == null ? null : macOs.getParent();
        Path bundle = contents == null ? null : contents.getParent();
        boolean inAnApp = bundle != null && macOs.getFileName().toString().equals("MacOS")
                && contents.getFileName().toString().equals("Contents")
                && bundle.getFileName().toString().endsWith(".app");
        return inAnApp ? Optional.of(bundle) : Optional.empty();
    }

    private static String triggerFor(Timing timing) {
        return switch (timing) {
            case Timing.Every every -> interval(every.unit().times(every.count()).toSeconds());
            case Timing.EveryDayAt daily -> calendar(daily.weekday().map(LaunchdAgents::weekday).orElse("")
                    + clock(daily.time().getHour(), daily.time().getMinute()));
            case Timing.At _, Timing.In _ -> throw new IllegalArgumentException("a one-off alarm counts to its time");
        };
    }

    private static String interval(long seconds) {
        return "<key>StartInterval</key><integer>" + seconds + "</integer>";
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
