package org.jebol.domain.eval;

import org.jebol.domain.value.*;

import java.util.Set;
import java.util.function.Function;

public final class BitsetActions implements Actions {

    private final BitsetValue members;

    public BitsetActions(BitsetValue members) {
        this.members = members;
    }

    @Override
    public Value subject() {
        return members;
    }

    @Override
    public Value poke(Value position, Value written) {
        members.requireChangeable();
        return hold(position, readBit(written));
    }

    private static boolean readBit(Value written) {
        return switch (written) {
            case NoneValue ignored -> false;
            case LogicValue logic -> logic.truth();
            case IntegerValue number -> number.magnitude() != 0;
            case DecimalValue number -> number.quantity() != 0;
            case PercentValue number -> number.quantity() != 0;
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, written);
        };
    }

    @Override
    public Value clear() {
        members.requireChangeable();
        members.clear();
        return members;
    }

    @Override
    public int measureLength() {
        return bitsReachedOver();
    }

    @Override
    public Value complement() {
        return members.complement();
    }

    @Override
    public Value append(Asked asked) {
        members.requireChangeable();
        return hold(asked.given(), true);
    }

    @Override
    public Value insert(Asked asked) {
        return append(asked);
    }

    private Value hold(Value named, boolean wanted) {
        if (!new NamedBits(named).writeInto(members, wanted != members.isComplemented())) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, named);
        }
        return members;
    }

    public void writeThroughPath(Value selector, Value written) {
        members.requireChangeable();
        boolean stored = written.isTruthy() != members.isComplemented();
        if (!new NamedBits(selector).writeInto(members, stored)) {
            throw Raised.of(EvaluationFailure.BAD_PATH_SET);
        }
    }

    public boolean holds(Value asked, boolean anyWillDo, boolean eitherCaseWillDo) {
        return new NamedBits(asked).areHeldBy(members, anyWillDo, eitherCaseWillDo);
    }

    public Value pickForPath(Value selector) {
        return LogicValue.of(holds(selector, false, false));
    }

    public Value remove(Set<String> refinements, Function<String, Value> argumentFor) {
        boolean byKey = refinements.contains("key");
        boolean byPart = refinements.contains("part");
        if (byKey && byPart) {
            throw Raised.of(EvaluationFailure.BAD_REFINES);
        }
        if (byKey) {
            return remove(argumentFor.apply("key"), NoneValue.none());
        }
        if (byPart) {
            Value range = argumentFor.apply("part");
            refuseWhatNamesNoRange(range);
            return remove(range, range);
        }
        throw Raised.of(EvaluationFailure.MISSING_ARG);
    }

    private Value remove(Value named, Value blamed) {
        if (!new NamedBits(named).writeInto(members, false)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, blamed);
        }
        return members;
    }

    private static void refuseWhatNamesNoRange(Value range) {
        boolean allowed = range instanceof BlockValue
                || range instanceof BinaryValue
                || range instanceof CharacterValue
                || range instanceof StringValue;
        if (!allowed) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, range);
        }
    }

    public int bitsReachedOver() {
        return members.octets().length * 8;
    }

    public boolean isEmptySet() {
        byte held = (byte) (members.isComplemented() ? 0xFF : 0);
        for (byte octet : members.octets()) {
            if (octet != held) {
                return false;
            }
        }
        return true;
    }

    public byte[] asOctets() {
        byte[] held = members.octets();
        if (!members.isComplemented()) {
            return held;
        }
        byte[] turned = new byte[held.length];
        for (int at = 0; at < held.length; at++) {
            turned[at] = (byte) ~held[at];
        }
        return turned;
    }

    public static Value makeFrom(Value source) {
        return source instanceof BitsetValue existing
                ? existing.duplicate()
                : new NamedBits(source).makeSet();
    }

    public static BitsetValue collectCharactersIn(String characters) {
        return BitsetValue.ofCharacters(characters.chars().toArray());
    }

    public static BitsetValue characterRange(int from, int to) {
        BitsetValue run = BitsetValue.of(new byte[0]);
        run.storeRun(from, to, true);
        return run;
    }

    public static BitsetValue lettersOfBothCases() {
        return join(characterRange('a', 'z'), characterRange('A', 'Z'));
    }

    public static BitsetValue listQuotedPrintableOctets() {
        StringBuilder allowed = new StringBuilder();
        for (int character = 0; character <= LAST_ASCII_CHARACTER; character++) {
            if (character != '=') {
                allowed.append((char) character);
            }
        }
        return collectCharactersIn(allowed.toString());
    }

    private static final int LAST_ASCII_CHARACTER = 127;

    public static BitsetValue join(BitsetValue first, BitsetValue second) {
        byte[] left = first.octets();
        byte[] right = second.octets();
        byte[] both = new byte[Math.max(left.length, right.length)];
        for (int at = 0; at < both.length; at++) {
            both[at] = (byte) ((at < left.length ? left[at] : 0)
                    | (at < right.length ? right[at] : 0));
        }
        return BitsetValue.of(both);
    }
}
