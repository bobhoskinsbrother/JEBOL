package dev.jebol.domain.read;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class AShortYearIsNearTheYearItIsReadInTest {

    private static final Instant LAST_SECOND_OF_2026 = Instant.parse("2026-12-31T23:59:59Z");
    private static final Instant FIRST_SECOND_OF_2027 = Instant.parse("2027-01-01T00:00:00Z");

    @ParameterizedTest(name = "in {0}, {1} is {2}")
    @CsvSource({
            "2026, 0, 2000", "2026, 26, 2026", "2026, 75, 2075", "2026, 76, 2076", "2026, 77, 1977", "2026, 99, 1999",
            "2027, 76, 2076", "2027, 77, 2077", "2027, 78, 1978", "2027, 80, 1980",
            "2050, 0, 2000", "2050, 99, 2099", "2051, 0, 2100", "2051, 1, 2001",
            "1999, 49, 1949", "1999, 48, 2048"})
    @DisplayName("a year of two digits is at most fifty years from the year it is read in")
    void isWithinFiftyYears(int readIn, int written, int meant) {
        assertThat(new ShortYears(readIn).expand(written)).isEqualTo(meant);
    }

    @Test
    @DisplayName("the year it is read in is the year in UTC, whatever the time is where it is read")
    void changesWithTheYearInUtc() {
        assertThat(ShortYears.readAt(LAST_SECOND_OF_2026).expand(77)).isEqualTo(1977);
        assertThat(ShortYears.readAt(FIRST_SECOND_OF_2027).expand(77)).isEqualTo(2077);
    }
}
