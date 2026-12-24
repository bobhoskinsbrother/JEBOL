package org.jebol.domain.eval;

import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.BitsetValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.CharacterValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.RefValue;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.List;

final class NamedBits {

    private static final int MOST_BITS_ALLOWED = 0x0FFFFFFF;
    private static final int NO_BITS_NAMED = -1;

    private final Value naming;

    NamedBits(Value naming) {
        this.naming = naming;
    }

    BitsetValue makeSet() {
        long highest = findHighest(naming);
        if (highest == NO_BITS_NAMED || highest > MOST_BITS_ALLOWED) {
            throw refuse();
        }
        if (naming instanceof IntegerValue) {
            return BitsetValue.of(new byte[((int) highest + 7) / 8]);
        }
        if (naming instanceof BinaryValue octets) {
            return BitsetValue.of(octets.octetsFromHere());
        }
        BitsetValue made = BitsetValue.of(new byte[0]);
        if (!writeInto(made, true)) {
            throw refuse();
        }
        return made;
    }

    private Raised refuse() {
        return Raised.of(EvaluationFailure.INVALID_ARG, naming);
    }

    private static long findHighest(Value value) {
        return switch (value) {
            case NoneValue nothing -> 0;
            case CharacterValue(int codepoint) -> codepoint;
            case IntegerValue number -> readBit(number);
            case RefValue reference -> NO_BITS_NAMED;
            case AnyStringValue text -> Character.MAX_CODE_POINT;
            case BinaryValue octets -> Math.max(0, octets.lengthFromHere() * 8L - 1);
            case BlockValue block -> findHighestIn(block.remaining());
            default -> NO_BITS_NAMED;
        };
    }

    private static long findHighestIn(List<Value> values) {
        long highest = 0;
        for (Value value : values) {
            highest = Math.max(highest, findHighest(value));
        }
        return highest;
    }

    boolean writeInto(BitsetValue set, boolean stored) {
        if (naming instanceof AnyBlockValue block) {
            return writeEach(block.remaining(), set, stored);
        }
        for (int codepoint : readCodepoints()) {
            set.store(codepoint, stored);
        }
        return true;
    }

    private static boolean writeEach(List<Value> named, BitsetValue set, boolean stored) {
        int at = 0;
        if (isWordAt(named, at, "not")) {
            set.turnComplemented();
            at++;
        }
        while (at < named.size()) {
            Value value = named.get(at);
            if (isSingleBit(value)) {
                Run run = Run.readAt(named, at);
                set.storeRun(run.from(), run.to(), stored);
                at += run.valuesRead();
            } else if (value instanceof AnyStringValue) {
                new NamedBits(value).writeInto(set, stored);
                at++;
            } else {
                int octetsAt = isWordAt(named, at, "bits") ? at + 1 : at;
                if (octetsAt == named.size()
                        || !(named.get(octetsAt) instanceof BinaryValue octets)) {
                    return false;
                }
                set.mergeOctets(octets.octetsFromHere());
                at = octetsAt + 1;
            }
        }
        return true;
    }

    boolean areHeldBy(BitsetValue set, boolean anyWillDo, boolean eitherCaseWillDo) {
        if (naming instanceof AnyBlockValue block) {
            return areEachHeldBy(set, block.remaining(), anyWillDo);
        }
        if (naming instanceof CharacterValue(int codepoint) && eitherCaseWillDo) {
            return set.holdsEitherCaseOf(codepoint);
        }
        for (int codepoint : readCodepoints()) {
            if (set.holds(codepoint) == anyWillDo) {
                return anyWillDo;
            }
        }
        return !anyWillDo;
    }

    private static boolean areEachHeldBy(BitsetValue set, List<Value> named, boolean anyWillDo) {
        int at = 0;
        while (at < named.size()) {
            Value value = named.get(at);
            boolean held;
            if (isSingleBit(value)) {
                Run run = Run.readAt(named, at);
                held = run.isHeldBy(set, anyWillDo);
                at += run.valuesRead();
            } else {
                refuseToAskAbout(value);
                held = new NamedBits(value).areHeldBy(set, anyWillDo, false);
                at++;
            }
            if (held == anyWillDo) {
                return anyWillDo;
            }
        }
        return true;
    }

    private static void refuseToAskAbout(Value value) {
        boolean isAsked = value instanceof BinaryValue
                || value instanceof AnyStringValue && !(value instanceof RefValue);
        if (!isAsked) {
            throw Raised.of(EvaluationFailure.INVALID_TYPE, value.datatype());
        }
    }

    private int[] readCodepoints() {
        return switch (naming) {
            case CharacterValue(int codepoint) -> new int[]{codepoint};
            case IntegerValue number -> new int[]{readBit(number)};
            case AnyStringValue text -> text.text().codePoints().toArray();
            case BinaryValue octets -> readOctets(octets.octetsFromHere());
            default -> throw Raised.of(EvaluationFailure.INVALID_TYPE, naming.datatype());
        };
    }

    private static int[] readOctets(byte[] octets) {
        int[] codepoints = new int[octets.length];
        for (int at = 0; at < octets.length; at++) {
            codepoints[at] = octets[at] & 0xFF;
        }
        return codepoints;
    }

    private static boolean isSingleBit(Value value) {
        return value instanceof CharacterValue || value instanceof IntegerValue;
    }

    private static boolean isWordAt(List<Value> named, int at, String canonical) {
        return at < named.size()
                && named.get(at) instanceof WordValue word
                && word.canonical().equals(canonical);
    }

    private static int readBit(Value value) {
        if (value instanceof CharacterValue(int codepoint)) {
            return codepoint;
        }
        long bit = ((IntegerValue) value).magnitude();
        if (bit < 0 || bit > Integer.MAX_VALUE) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, value);
        }
        return (int) bit;
    }

    private record Run(int from, int to, int valuesRead) {

        static Run readAt(List<Value> named, int at) {
            Value opening = named.get(at);
            int from = readBit(opening);
            if (!isWordAt(named, at + 1, "-")) {
                return new Run(from, from, 1);
            }
            Value closing = at + 2 < named.size() ? named.get(at + 2) : UnsetValue.unset();
            if (opening.datatype() != closing.datatype()) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, closing);
            }
            int to = readBit(closing);
            if (to < from) {
                throw Raised.of(EvaluationFailure.PAST_END, closing);
            }
            return new Run(from, to, 3);
        }

        boolean isHeldBy(BitsetValue set, boolean anyWillDo) {
            for (long codepoint = from; codepoint <= to; codepoint++) {
                if (set.holds((int) codepoint) == anyWillDo) {
                    return anyWillDo;
                }
            }
            return !anyWillDo;
        }
    }
}
