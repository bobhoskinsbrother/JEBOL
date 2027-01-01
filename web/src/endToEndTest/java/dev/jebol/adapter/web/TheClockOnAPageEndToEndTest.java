package dev.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@ExtendWith(TheSuitesPageBrowsers.class)
class TheClockOnAPageEndToEndTest {

    private static final DateTimeFormatter AS_PRINTED =
            DateTimeFormatter.ofPattern("yyyy-M-d H:mm[:ss]", Locale.ROOT);
    private static final String TELLING_THE_TIME = """
            Rebol [title: "Clock"]
            tell: func [moment] [
                print rejoin [
                    moment/year "-" moment/month "-" moment/day " "
                    form to time! reduce [moment/hour moment/minute to integer! moment/second]
                ]
            ]
            moment: now
            tell moment
            print moment/zone
            print now/zone
            tell now/utc
            print "done"
            """;
    private static final Map<ZoneOffset, String> AS_REBOL_WRITES = Map.of(
            ZoneOffset.ofHours(9), "9:00", ZoneOffset.ofHoursMinutes(5, 30), "5:30",
            ZoneOffset.ofHours(-5), "-5:00", ZoneOffset.ofHours(-4), "-4:00",
            ZoneOffset.ofHours(-3), "-3:00", ZoneOffset.UTC, "0:00");

    private final PageBrowsers browsers;

    TheClockOnAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    private static Instant readMoment(String printed, ZoneOffset offset) {
        return LocalDateTime.parse(printed, AS_PRINTED).toInstant(offset);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Asia/Tokyo", "Asia/Kolkata", "America/New_York", "America/Coyhaique", "UTC"})
    @DisplayName("on a page, NOW gives the user's local time and its zone, and the right moment")
    void tellsLocalTime(String zone) throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(TELLING_THE_TIME);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)
                     .whoseClockIsIn(zone).opensThePage()) {

            operator.waitUntilOutputContains("done");

            List<String> printed = operator.readOutput();
            List<String> told = printed.subList(printed.indexOf("done") - 4, printed.indexOf("done"));
            Instant now = Instant.now();
            ZoneOffset offset = ZoneId.of(zone).getRules().getOffset(now);
            assertThat(told.subList(1, 3)).containsOnly(AS_REBOL_WRITES.get(offset));
            assertThat(readMoment(told.get(0), offset)).isCloseTo(now, within(1, ChronoUnit.MINUTES));
            assertThat(readMoment(told.get(3), ZoneOffset.UTC)).isCloseTo(now, within(1, ChronoUnit.MINUTES));
        }
    }

    @Test
    @DisplayName("on a page, the time of a position is in the user's zone too")
    void givesPositionsLocalTime() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running("""
                Rebol [title: "Where"]
                here: read location://
                print here/time/zone
                print "done"
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)
                     .whoseBrowserIsAt(35.7, 139.7, 20).whoseClockIsIn("Asia/Tokyo").opensThePage()) {

            operator.waitUntilOutputContains("done");

            assertThat(operator.readOutput()).contains("9:00");
        }
    }
}
