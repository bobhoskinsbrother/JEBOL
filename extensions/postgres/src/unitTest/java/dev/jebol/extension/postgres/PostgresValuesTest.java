package dev.jebol.extension.postgres;

import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.CharacterValue;
import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.MoneyValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.PercentValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.TimeValue;
import dev.jebol.domain.value.Value;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.postgresql.core.Oid;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PostgresValuesTest {

    private static Value read(int type, String text) {
        return PostgresValues.read(type, text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("null is none, whatever the type")
    void readsNull() {
        assertThat(PostgresValues.read(Oid.INT4, null)).isEqualTo(NoneValue.none());
    }

    @Test
    @DisplayName("the widest bigint and an oid above two billion are whole")
    void readsIntegers() {
        assertThat(read(Oid.INT8, "-9223372036854775808")).isEqualTo(IntegerValue.of(Long.MIN_VALUE));
        assertThat(read(Oid.OID, "4294967295")).isEqualTo(IntegerValue.of(4294967295L));
    }

    @ParameterizedTest
    @CsvSource({"-infinity", "NaN", "1e400", "Infinity"})
    @DisplayName("a number decimal! cannot hold is its text")
    void keepsTextOfNumbers(String text) {
        assertThat(read(Oid.NUMERIC, text.replace("infinity", "Infinity")))
                .hasToString(StringValue.of(text.replace("infinity", "Infinity")).toString());
    }

    @Test
    @DisplayName("numbers, logic and bytes")
    void readsPlainTypes() {
        assertThat(read(Oid.NUMERIC, "12.50")).isEqualTo(DecimalValue.of(12.5));
        assertThat(read(Oid.BOOL, "t")).isEqualTo(LogicValue.of(true));
        assertThat(read(Oid.BOOL, "f")).isEqualTo(LogicValue.of(false));
        assertThat(((BinaryValue) read(Oid.BYTEA, "\\x00ff")).octetsFromHere()).containsExactly(0, 0xFF);
    }

    @ParameterizedTest
    @CsvSource({
            "1082, 2026-12-19, 19-Dec-2026",
            "1082, 0044-03-15 BC, 0044-03-15 BC",
            "1082, infinity, infinity",
            "1082, 99999-01-01, 99999-01-01",
            "1083, 24:00:00, 24:00",
            "1083, 01:02:03.000004, 1:02:03.000004",
            "1114, 2026-12-19 00:00:00, 19-Dec-2026/0:00",
            "1184, 2026-12-19 10:11:12.5+05:45, 19-Dec-2026/10:11:12.5+5:45",
            "1184, 2026-12-19 10:11:12-08, 19-Dec-2026/10:11:12-8:00",
            "1184, 1890-01-01 00:53:28+00:53:28, 1890-01-01 00:53:28+00:53:28",
            "1184, 1890-01-01 00:00:00+00:53, 1890-01-01 00:00:00+00:53",
            "1266, 10:00:00+02, 10:00:00+02",
            "2950, 0b2f, 0b2f",
    })
    @DisplayName("dates and times are theirs, and what date! cannot hold is its text")
    void readsDatesAndTimes(int type, String text, String shown) {
        Value value = read(type, text);

        assertThat(value instanceof StringValue string ? string.text() : value.toString()).isEqualTo(shown);
    }

    @Test
    @DisplayName("a timestamp without a zone has none, and one in UTC has zero")
    void tellsZonesApart() {
        assertThat(((DateValue) read(Oid.TIMESTAMP, "2026-12-19 10:00:00")).zoneMinutes()).isEmpty();
        assertThat(((DateValue) read(Oid.TIMESTAMPTZ, "2026-12-19 10:00:00+00")).zoneMinutes())
                .isEqualTo(Optional.of(0));
    }

    @Test
    @DisplayName("values go as text the server reads as the column's type")
    void writesValues() {
        assertThat(PostgresValues.write(NoneValue.none())).isEmpty();
        assertThat(PostgresValues.write(IntegerValue.of(-7))).contains("-7");
        assertThat(PostgresValues.write(DecimalValue.of(1.5))).contains("1.5");
        assertThat(PostgresValues.write(PercentValue.of(0.25))).contains("0.25");
        assertThat(PostgresValues.write(MoneyValue.of(new BigDecimal("12.50"), "EUR"))).contains("12.50");
        assertThat(PostgresValues.write(LogicValue.of(false))).contains("f");
        assertThat(PostgresValues.write(StringValue.of("it's"))).contains("it's");
        assertThat(PostgresValues.write(BinaryValue.ofBytes(new byte[]{0, (byte) 0xCA}))).contains("\\x00ca");
        assertThat(PostgresValues.write(TimeValue.of(1, 2, 3, 0))).contains("1:02:03");
    }

    @Test
    @DisplayName("dates go as ISO 8601, with their zone when they have one, zero included")
    void writesDates() {
        TimeValue ten = TimeValue.of(10, 0, 0, 0);

        assertThat(PostgresValues.write(DateValue.of(2026, 12, 19))).contains("2026-12-19");
        assertThat(PostgresValues.write(DateValue.of(2026, 12, 19, ten))).contains("2026-12-19T10:00:00");
        assertThat(PostgresValues.write(new DateValue(2026, 12, 19, Optional.of(ten), Optional.of(0))))
                .contains("2026-12-19T10:00:00+00");
        assertThat(PostgresValues.write(new DateValue(2026, 12, 19, Optional.of(ten), Optional.of(-90))))
                .contains("2026-12-19T10:00:00-01:30");
    }

    @Test
    @DisplayName("any other value is refused")
    void refusesOtherValues() {
        assertThatThrownBy(() -> PostgresValues.write(CharacterValue.of('a')))
                .hasMessage("[POSTGRES] Unsupported value type!");
    }
}
