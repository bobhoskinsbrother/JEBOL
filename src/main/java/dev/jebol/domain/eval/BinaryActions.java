package dev.jebol.domain.eval;

import dev.jebol.domain.value.BinaryStorage;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.CharacterValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;

import java.util.List;

public final class BinaryActions extends SeriesActions {

    private final BinaryValue bytes;

    public BinaryActions(BinaryValue bytes) {
        this.bytes = bytes;
    }

    @Override
    BinaryValue held() {
        return bytes;
    }

    @Override
    public Value poke(Value position, Value written) {
        int at = findPokedStoragePosition(position);
        bytes.storage().set(at, readOctetPokedFrom(written));
        return written;
    }

    private int readOctetPokedFrom(Value written) {
        return switch (written) {
            case IntegerValue number -> asOctet(number);
            case CharacterValue letter when letter.codepoint() > 0xFF ->
                    throw Raised.of(EvaluationFailure.OUT_OF_RANGE, letter);
            case CharacterValue(int codepoint) -> codepoint;
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, written);
        };
    }

    private int asOctet(IntegerValue wanted) {
        if (wanted.magnitude() < 0 || wanted.magnitude() > CharacterValue.MAXIMUM_CODEPOINT) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, wanted);
        }
        if (wanted.magnitude() > 255) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, wanted);
        }
        return (int) wanted.magnitude();
    }

    @Override
    public void takeOutFrom(int oneBasedIndex, int howMany) {
        bytes.storage().removeFrom(oneBasedIndex, howMany);
    }

    @Override
    public void moveItems(int fromIndex, int toIndex, int howMany) {
        bytes.storage().moveItems(fromIndex, toIndex, howMany);
    }

    @Override
    Value ofSameKindHolding(List<Value> items) {
        return BinaryValue.of(items.stream()
                .mapToInt(item -> (int) ((IntegerValue) item).magnitude()).toArray());
    }

    @Override
    public Value clear() {
        return clearFromHere();
    }

    @Override
    public Value complement() {
        byte[] flipped = bytes.octetsFromHere();
        for (int at = 0; at < flipped.length; at++) {
            flipped[at] = (byte) ~flipped[at];
        }
        return new BinaryValue(new BinaryStorage(flipped), 1);
    }

    @Override
    public Value append(Asked asked) {
        for (int octet : asked.contribution().octets()) {
            bytes.storage().append(octet);
        }
        return bytes.head();
    }

    @Override
    public Value insert(Asked asked) {
        BinaryValue held = (BinaryValue) bytes.clampToTail();
        int[] octets = asked.contribution().octets();
        held.storage().insertAllAt(held.index(), octets);
        return held.atIndex(held.index() + octets.length);
    }
}
