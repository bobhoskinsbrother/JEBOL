package dev.jebol.extension.postgres;

import dev.jebol.domain.value.AnyDecimalValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.MoneyValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.TimeValue;
import dev.jebol.domain.value.Value;
import org.postgresql.core.Oid;
import org.postgresql.util.PGbytea;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PostgresValues {

    private static final String UNSUPPORTED = "[POSTGRES] Unsupported value type!";

    private static final String DATE = "(\\d{4,5})-(\\d\\d)-(\\d\\d)";

    private static final String CLOCK = "(\\d\\d):(\\d\\d):(\\d\\d)(?:\\.(\\d{1,6}))?";

    private static final Pattern ONLY_DATE = Pattern.compile(DATE);

    private static final Pattern ONLY_TIME = Pattern.compile(CLOCK);

    private static final Pattern TIMESTAMP =
            Pattern.compile(DATE + " " + CLOCK + "(?:([+-])(\\d\\d)(?::(\\d\\d))?)?");

    private static final int FIRST_OF_THE_CLOCK = 4;

    private static final int ZONE_SIGN = 8;

    private static final int MICROSECOND_DIGITS = 6;

    private static final int NANOSECONDS_IN_MICROSECOND = 1000;

    private static final int MINUTES_IN_HOUR = 60;

    private static final int LARGEST_YEAR = 16_383;

    private static final int ZONE_STEP_MINUTES = 15;

    private static final int LARGEST_ZONE_MINUTES = 15 * MINUTES_IN_HOUR + 45;

    private PostgresValues() {
    }

    static Value read(int type, byte[] text) {
        if (text == null) {
            return NoneValue.none();
        }
        String written = new String(text, StandardCharsets.UTF_8);
        return switch (type) {
            case Oid.INT2, Oid.INT4, Oid.INT8, Oid.OID -> IntegerValue.of(Long.parseLong(written));
            case Oid.FLOAT4, Oid.FLOAT8, Oid.NUMERIC -> readDecimal(written);
            case Oid.BOOL -> LogicValue.of(written.equals("t"));
            case Oid.BYTEA -> readBytes(text);
            case Oid.DATE -> readDate(written);
            case Oid.TIMESTAMP, Oid.TIMESTAMPTZ -> readTimestamp(written);
            case Oid.TIME -> readTime(written);
            default -> StringValue.of(written);
        };
    }

    private static Value readDecimal(String written) {
        double number = Double.parseDouble(written);
        return Double.isFinite(number) ? DecimalValue.of(number) : StringValue.of(written);
    }

    private static Value readBytes(byte[] text) {
        try {
            return BinaryValue.ofBytes(PGbytea.toBytes(text));
        } catch (SQLException unreadable) {
            throw PostgresFailure.from(unreadable);
        }
    }

    private static Value readDate(String written) {
        Matcher parts = ONLY_DATE.matcher(written);
        return parts.matches() && isYearHeld(parts)
                ? DateValue.of(readNumber(parts, 1), readNumber(parts, 2), readNumber(parts, 3))
                : StringValue.of(written);
    }

    private static Value readTime(String written) {
        Matcher parts = ONLY_TIME.matcher(written);
        return parts.matches() ? readClock(parts, 1) : StringValue.of(written);
    }

    private static Value readTimestamp(String written) {
        Matcher parts = TIMESTAMP.matcher(written);
        if (!parts.matches() || !isYearHeld(parts)) {
            return StringValue.of(written);
        }
        Optional<Integer> zone = Optional.ofNullable(parts.group(ZONE_SIGN)).map(sign -> readZone(sign, parts));
        if (zone.filter(minutes -> !isZoneHeld(minutes)).isPresent()) {
            return StringValue.of(written);
        }
        return new DateValue(readNumber(parts, 1), readNumber(parts, 2), readNumber(parts, 3),
                Optional.of(readClock(parts, FIRST_OF_THE_CLOCK)), zone);
    }

    private static boolean isYearHeld(Matcher parts) {
        return readNumber(parts, 1) <= LARGEST_YEAR;
    }

    private static boolean isZoneHeld(int minutes) {
        return minutes % ZONE_STEP_MINUTES == 0 && Math.abs(minutes) <= LARGEST_ZONE_MINUTES;
    }

    private static int readZone(String sign, Matcher parts) {
        String minutes = parts.group(ZONE_SIGN + 2);
        int size = readNumber(parts, ZONE_SIGN + 1) * MINUTES_IN_HOUR
                + (minutes == null ? 0 : Integer.parseInt(minutes));
        return sign.equals("-") ? -size : size;
    }

    private static TimeValue readClock(Matcher parts, int first) {
        String fraction = parts.group(first + 3);
        long microseconds = fraction == null
                ? 0
                : Long.parseLong(fraction + "0".repeat(MICROSECOND_DIGITS - fraction.length()));
        return TimeValue.of(readNumber(parts, first), readNumber(parts, first + 1), readNumber(parts, first + 2),
                microseconds * NANOSECONDS_IN_MICROSECOND);
    }

    private static int readNumber(Matcher parts, int group) {
        return Integer.parseInt(parts.group(group));
    }

    static Optional<String> write(Value value) {
        return switch (value) {
            case NoneValue none -> Optional.empty();
            case IntegerValue whole -> Optional.of(String.valueOf(whole.magnitude()));
            case AnyDecimalValue number -> Optional.of(String.valueOf(number.quantity()));
            case MoneyValue money -> Optional.of(writeMoney(money));
            case LogicValue logic -> Optional.of(logic.isTruthy() ? "t" : "f");
            case AnyStringValue text -> Optional.of(text.text());
            case BinaryValue binary -> Optional.of("\\x" + HexFormat.of().formatHex(binary.octetsFromHere()));
            case DateValue date -> Optional.of(date.writeInIsoForm() + (isWrittenInUtc(date) ? "+00" : ""));
            case TimeValue time -> Optional.of(time.toString());
            default -> throw PostgresFailure.withoutState(UNSUPPORTED);
        };
    }

    private static boolean isWrittenInUtc(DateValue date) {
        return date.zoneMinutes().filter(minutes -> minutes == 0).isPresent();
    }

    private static String writeMoney(MoneyValue money) {
        BigDecimal amount = money.amount();
        return (money.negative() ? amount.abs().negate() : amount).toPlainString();
    }
}
