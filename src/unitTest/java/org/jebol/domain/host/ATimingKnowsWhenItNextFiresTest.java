package org.jebol.domain.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ATimingKnowsWhenItNextFiresTest {

    private static final LocalDateTime SATURDAY_TEN = LocalDateTime.of(2026, 11, 28, 10, 0);

    @Test
    @DisplayName("an alarm at a time fires at the next time it comes round, today or tomorrow")
    void atATimeIsTheNextOne() {
        assertThat(new Timing.At(Optional.empty(), LocalTime.of(7, 0)).nextFiringAfter(SATURDAY_TEN))
                .isEqualTo(LocalDateTime.of(2026, 11, 29, 7, 0));
        assertThat(new Timing.At(Optional.empty(), LocalTime.of(11, 0)).nextFiringAfter(SATURDAY_TEN))
                .isEqualTo(LocalDateTime.of(2026, 11, 28, 11, 0));
    }

    @Test
    @DisplayName("an alarm on a date fires on that date")
    void onADate() {
        assertThat(new Timing.At(Optional.of(LocalDate.of(2026, 12, 1)), LocalTime.of(7, 30))
                .nextFiringAfter(SATURDAY_TEN)).isEqualTo(LocalDateTime.of(2026, 12, 1, 7, 30));
    }

    @Test
    @DisplayName("an alarm in a while fires that long after now")
    void inAWhile() {
        assertThat(new Timing.In(90, Timing.Unit.MINUTES).nextFiringAfter(SATURDAY_TEN))
                .isEqualTo(LocalDateTime.of(2026, 11, 28, 11, 30));
    }

    @ParameterizedTest(name = "every {0} at 7:00 next fires on the {1}th")
    @CsvSource({"SATURDAY, 5", "SUNDAY, 29", "MONDAY, 30"})
    @DisplayName("an alarm every weekday at a time fires on the next such day still to come")
    void everyWeekday(DayOfWeek weekday, int day) {
        int month = day < 28 ? 12 : 11;
        assertThat(new Timing.EveryDayAt(Optional.of(weekday), LocalTime.of(7, 0)).nextFiringAfter(SATURDAY_TEN))
                .isEqualTo(LocalDateTime.of(2026, month, day, 7, 0));
    }

    @Test
    @DisplayName("an alarm every day at a time fires at its next time")
    void everyDay() {
        assertThat(new Timing.EveryDayAt(Optional.empty(), LocalTime.of(8, 30)).nextFiringAfter(SATURDAY_TEN))
                .isEqualTo(LocalDateTime.of(2026, 11, 29, 8, 30));
    }

    @Test
    @DisplayName("a scheduled-job's next run is one interval from now")
    void aJobsNextRun() {
        assertThat(new Timing.Every(15, Timing.Unit.MINUTES).nextFiringAfter(SATURDAY_TEN))
                .isEqualTo(LocalDateTime.of(2026, 11, 28, 10, 15));
    }

    @Test
    @DisplayName("only an alarm at a time, on a date or in a while fires once")
    void whichFireOnce() {
        assertThat(new Timing.At(Optional.empty(), LocalTime.NOON).isOneOff()).isTrue();
        assertThat(new Timing.In(1, Timing.Unit.HOURS).isOneOff()).isTrue();
        assertThat(new Timing.EveryDayAt(Optional.empty(), LocalTime.NOON).isOneOff()).isFalse();
        assertThat(new Timing.Every(1, Timing.Unit.HOURS).isOneOff()).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "every 15 MINUTES",
            "in 2 HOURS",
            "at - 07:00",
            "at 2026-12-01 07:30",
            "every-day-at - 08:30",
            "every-day-at MONDAY 07:00"})
    @DisplayName("a timing is written as text and read back as itself, for a platform to keep")
    void roundTripsAsText(String written) {
        assertThat(Timing.write(Timing.read(written))).isEqualTo(written);
    }
}
