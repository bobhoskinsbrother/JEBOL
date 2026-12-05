package org.jebol.adapter.host;

import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Timing;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.Optional;

public final class ScheduledTasks {

    private static final DateTimeFormatter MOMENT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final String DAILY = "<ScheduleByDay><DaysInterval>1</DaysInterval></ScheduleByDay>";

    private final String identity;
    private final Path launcher;
    private final Optional<String> userSid;

    public ScheduledTasks(String identity, Path launcher, Optional<String> userSid) {
        this.identity = identity;
        this.launcher = launcher;
        this.userSid = userSid;
    }

    public String taskName(String name) {
        return "\\JEBOL\\" + identity + "\\" + name;
    }

    public String taskXmlFor(Firing firing, LocalDateTime now) {
        boolean isAlarm = firing.kind() == Firing.Kind.ALARM;
        return """
                <?xml version="1.0" encoding="UTF-16"?>
                <Task version="1.2" xmlns="http://schemas.microsoft.com/windows/2004/02/mit/task">
                  <RegistrationInfo>%s<Description>%s: %s</Description></RegistrationInfo>
                  <Triggers>
                %s  </Triggers>
                  <Settings>
                    <MultipleInstancesPolicy>IgnoreNew</MultipleInstancesPolicy>
                    <DisallowStartIfOnBatteries>false</DisallowStartIfOnBatteries>
                    <StopIfGoingOnBatteries>false</StopIfGoingOnBatteries>
                    <StartWhenAvailable>%s</StartWhenAvailable>
                    <WakeToRun>%s</WakeToRun>
                    <ExecutionTimeLimit>PT0S</ExecutionTimeLimit>
                  </Settings>
                  <Actions>
                    <Exec>
                      <Command>%s</Command>
                      <Arguments>--fired %s %s</Arguments>
                    </Exec>
                  </Actions>
                </Task>
                """.formatted(securityDescriptorForUser(), XmlText.escape(identity), XmlText.escape(firing.name()),
                triggerFor(firing.timing(), now), !isAlarm, isAlarm,
                XmlText.escape(launcher.toString().replace('/', '\\')),
                firing.kind().name().toLowerCase(Locale.ROOT), XmlText.escape(firing.name()));
    }

    private String securityDescriptorForUser() {
        return userSid.map(sid -> "<SecurityDescriptor>D:(A;;FA;;;" + XmlText.escape(sid) + ")</SecurityDescriptor>")
                .orElse("");
    }

    private static String triggerFor(Timing timing, LocalDateTime now) {
        String starting = "      <StartBoundary>" + timing.nextFiringAfter(now).format(MOMENT) + "</StartBoundary>\n";
        return switch (timing) {
            case Timing.Every every -> "    <TimeTrigger>\n" + starting
                    + "      <Repetition><Interval>" + every.unit().times(every.count()) + "</Interval></Repetition>\n"
                    + "    </TimeTrigger>\n";
            case Timing.At _, Timing.In _ -> "    <TimeTrigger>\n" + starting + "    </TimeTrigger>\n";
            case Timing.EveryDayAt daily -> "    <CalendarTrigger>\n" + starting
                    + "      " + daily.weekday().map(ScheduledTasks::weekly).orElse(DAILY) + "\n"
                    + "    </CalendarTrigger>\n";
        };
    }

    private static String weekly(DayOfWeek day) {
        return "<ScheduleByWeek><WeeksInterval>1</WeeksInterval><DaysOfWeek><"
                + day.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + "/></DaysOfWeek></ScheduleByWeek>";
    }
}
