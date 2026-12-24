package org.jebol.domain.eval;

import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.CharacterValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Molder;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.stream.Collectors;

public final class StringActions extends SeriesActions {

    private final AnyStringValue text;

    public StringActions(AnyStringValue text) {
        this.text = text;
    }

    @Override
    AnyStringValue held() {
        return text;
    }

    @Override
    public Value poke(Value position, Value written) {
        text.storage().set(findPokedStoragePosition(position), readCodepointPokedFrom(written));
        return written;
    }

    private int readCodepointPokedFrom(Value written) {
        return switch (written) {
            case CharacterValue letter -> letter.codepoint();
            case IntegerValue number
                    when number.magnitude() >= 0
                    && number.magnitude() <= CharacterValue.MAXIMUM_CODEPOINT ->
                    (int) number.magnitude();
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, written);
        };
    }

    @Override
    public void takeOutFrom(int oneBasedIndex, int howMany) {
        text.storage().removeFrom(oneBasedIndex, howMany);
    }

    @Override
    public void moveItems(int fromIndex, int toIndex, int howMany) {
        text.storage().moveItems(fromIndex, toIndex, howMany);
    }

    @Override
    Value ofSameKindHolding(List<Value> items) {
        return text.wrap(items.stream()
                .map(Molder::form).collect(Collectors.joining()));
    }

    @Override
    public Value clear() {
        return clearFromHere();
    }

    @Override
    public Value append(Asked asked) {
        asked.contribution().text().codePoints().forEach(text.storage()::append);
        return text.head();
    }

    @Override
    public Value insert(Asked asked) {
        AnyStringValue held = (AnyStringValue) text.clampToTail();
        int[] added = asked.contribution().text().codePoints().toArray();
        held.storage().insertAllAt(held.index(), added);
        return held.atIndex(held.index() + added.length);
    }
}
