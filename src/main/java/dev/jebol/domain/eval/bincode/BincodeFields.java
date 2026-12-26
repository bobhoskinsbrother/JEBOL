package dev.jebol.domain.eval.bincode;

import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.CharacterValue;
import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.TimeValue;
import dev.jebol.domain.value.Value;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Map;
import java.util.Optional;

final class BincodeFields {

    private static final long LARGEST_THIRTY_TWO_BITS = 0xFFFF_FFFFL;

    private static final Map<String, BincodeField> BY_CODE = Map.ofEntries(
            Map.entry("pad", new Padding()),
            Map.entry("bytes", new Bytes()),
            Map.entry("encodedu32", new SevenBits(LARGEST_THIRTY_TWO_BITS)),
            Map.entry("encodedu64", new SevenBits(Long.MAX_VALUE)),
            Map.entry("vint", new VariableNumber()),
            Map.entry("random-bytes", new RandomBytes()),
            Map.entry("msdos-date", new DosDate()),
            Map.entry("msdos-time", new DosTime()),
            Map.entry("msdos-datetime", new DosDateTime()));

    private BincodeFields() {
    }

    static Optional<BincodeField> named(String code) {
        return BincodeNumber.writtenBy(code).<BincodeField>map(WholeNumber::new)
                .or(() -> BincodeNumber.lengthWrittenBy(code).map(CountedBytes::new))
                .or(() -> BincodeFloat.named(code).map(FloatNumber::new))
                .or(() -> Optional.ofNullable(BY_CODE.get(code)));
    }

    static int requireThirtyTwoBits(Value count) {
        long number = wholeNumberIn(count);
        if (number != (int) number) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, count);
        }
        return (int) number;
    }

    private static long wholeNumberIn(Value number) {
        return number instanceof CharacterValue(int codepoint)
                ? codepoint
                : ((IntegerValue) number).magnitude();
    }

    static byte[] octetsIn(Value carrying) {
        return carrying instanceof BinaryValue octets
                ? octets.octetsFromHere()
                : ((AnyStringValue) carrying).text().getBytes(StandardCharsets.UTF_8);
    }

    private static boolean carriesOctets(Value argument) {
        return argument instanceof BinaryValue || argument instanceof AnyStringValue;
    }

    private record WholeNumber(BincodeNumber number) implements BincodeField {

        @Override
        public boolean takes(Value argument) {
            return argument instanceof IntegerValue || argument instanceof CharacterValue;
        }

        @Override
        public long measure(Value argument, long position) {
            return number.width();
        }

        @Override
        public byte[] write(Value argument, int position) {
            long wanted = wholeNumberIn(argument);
            if (!number.canHold(wanted)) {
                throw Raised.of(EvaluationFailure.OUT_OF_RANGE, argument);
            }
            return number.write(wanted);
        }
    }

    private record FloatNumber(BincodeFloat number) implements BincodeField {

        @Override
        public boolean takes(Value argument) {
            return argument instanceof IntegerValue || argument instanceof DecimalValue;
        }

        @Override
        public long measure(Value argument, long position) {
            return number.width();
        }

        @Override
        public byte[] write(Value argument, int position) {
            return number.write(argument instanceof DecimalValue decimal
                    ? decimal.quantity()
                    : wholeNumberIn(argument));
        }
    }

    private record Bytes() implements BincodeField {

        @Override
        public boolean takes(Value argument) {
            return carriesOctets(argument);
        }

        @Override
        public long measure(Value argument, long position) {
            return octetsIn(argument).length;
        }

        @Override
        public byte[] write(Value argument, int position) {
            return octetsIn(argument);
        }
    }

    private record CountedBytes(BincodeNumber length) implements BincodeField {

        @Override
        public boolean takes(Value argument) {
            return carriesOctets(argument);
        }

        @Override
        public long measure(Value argument, long position) {
            int counted = octetsIn(argument).length;
            if (counted > length.largest()) {
                throw Raised.of(EvaluationFailure.OUT_OF_RANGE, argument);
            }
            return (long) length.width() + counted;
        }

        @Override
        public byte[] write(Value argument, int position) {
            byte[] octets = octetsIn(argument);
            byte[] written = new byte[length.width() + octets.length];
            System.arraycopy(length.write(octets.length), 0, written, 0, length.width());
            System.arraycopy(octets, 0, written, length.width(), octets.length);
            return written;
        }
    }

    private abstract static class CountField implements BincodeField {

        @Override
        public final boolean takes(Value argument) {
            return argument instanceof IntegerValue;
        }
    }

    private static final class Padding extends CountField {

        @Override
        public long measure(Value argument, long position) {
            int multiple = requireThirtyTwoBits(argument);
            if (multiple < 0) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, argument);
            }
            long over = multiple == 0 ? 0 : position % multiple;
            return over == 0 ? 0 : multiple - over;
        }

        @Override
        public byte[] write(Value argument, int position) {
            return new byte[(int) measure(argument, position)];
        }
    }

    private static final class RandomBytes extends CountField {

        @Override
        public long measure(Value argument, long position) {
            int count = requireThirtyTwoBits(argument);
            if (count < 0) {
                throw Raised.of(EvaluationFailure.PAST_END);
            }
            return count;
        }

        @Override
        public byte[] write(Value argument, int position) {
            byte[] drawn = new byte[(int) measure(argument, position)];
            new SecureRandom().nextBytes(drawn);
            return drawn;
        }
    }

    private static final class SevenBits extends CountField {

        private static final int BITS = 7;
        private static final int ALL_SEVEN = 0x7F;
        private static final int MORE_FOLLOW = 0x80;

        private final long largest;

        private SevenBits(long largest) {
            this.largest = largest;
        }

        @Override
        public long measure(Value argument, long position) {
            return countOctets(wholeNumberIn(argument));
        }

        private static int countOctets(long number) {
            int octets = 1;
            for (long left = number >>> BITS; left != 0; left >>>= BITS) {
                octets++;
            }
            return octets;
        }

        @Override
        public byte[] write(Value argument, int position) {
            long left = cutToWidth(argument);
            byte[] octets = new byte[countOctets(left)];
            for (int at = 0; at < octets.length; at++) {
                octets[at] = (byte) (left & ALL_SEVEN | (at < octets.length - 1 ? MORE_FOLLOW : 0));
                left >>>= BITS;
            }
            return octets;
        }

        private long cutToWidth(Value argument) {
            long number = wholeNumberIn(argument);
            if (largest == Long.MAX_VALUE) {
                return number;
            }
            if (number > largest || number < -largest) {
                throw Raised.of(EvaluationFailure.OUT_OF_RANGE, argument);
            }
            return number & largest;
        }
    }

    private static final class VariableNumber extends CountField {

        private static final int BITS = 7;
        private static final int FIRST_BIT = 0x80;

        @Override
        public long measure(Value argument, long position) {
            long number = wholeNumberIn(argument);
            if (number < 0) {
                throw Raised.of(EvaluationFailure.OUT_OF_RANGE, argument);
            }
            int octets = 1;
            for (long left = number >>> BITS; left != 0; left >>>= BITS) {
                octets++;
            }
            return octets;
        }

        @Override
        public byte[] write(Value argument, int position) {
            byte[] octets = new byte[(int) measure(argument, position)];
            long left = wholeNumberIn(argument);
            for (int at = octets.length - 1; at > 0; at--) {
                octets[at] = (byte) left;
                left >>>= Byte.SIZE;
            }
            octets[0] = (byte) (left | FIRST_BIT >> (octets.length - 1));
            return octets;
        }
    }

    private static final class DosTime implements BincodeField {

        @Override
        public boolean takes(Value argument) {
            return argument instanceof DateValue || argument instanceof TimeValue;
        }

        @Override
        public long measure(Value argument, long position) {
            return Short.BYTES;
        }

        @Override
        public byte[] write(Value argument, int position) {
            return DosClock.writeTime(argument);
        }
    }

    private static final class DosDate implements BincodeField {

        @Override
        public boolean takes(Value argument) {
            return argument instanceof DateValue;
        }

        @Override
        public long measure(Value argument, long position) {
            return Short.BYTES;
        }

        @Override
        public byte[] write(Value argument, int position) {
            return DosClock.writeDate((DateValue) argument);
        }
    }

    private static final class DosDateTime implements BincodeField {

        @Override
        public boolean takes(Value argument) {
            return argument instanceof DateValue;
        }

        @Override
        public long measure(Value argument, long position) {
            return Integer.BYTES;
        }

        @Override
        public byte[] write(Value argument, int position) {
            byte[] time = DosClock.writeTime(argument);
            byte[] date = DosClock.writeDate((DateValue) argument);
            return new byte[] {time[0], time[1], date[0], date[1]};
        }
    }
}
