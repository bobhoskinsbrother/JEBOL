package org.jebol.domain.eval;

import org.jebol.domain.value.*;

import java.util.Optional;

public interface Actions {

    static Optional<Actions> of(Value subject) {
        return switch (subject) {
            case BitsetValue members -> Optional.of(new BitsetActions(members));
            case MapValue pairs -> Optional.of(new MapActions(pairs));
            case BinaryValue bytes -> Optional.of(new BinaryActions(bytes));
            case AnyStringValue text -> Optional.of(new StringActions(text));
            case AnyBlockValue block -> Optional.of(new BlockActions(block));
            case ObjectValue object -> Optional.of(new ObjectActions(object));
            case GobValue gob -> Optional.of(new GobActions(gob));
            case ImageValue picture -> Optional.of(new ImageActions(picture));
            case VectorValue numbers -> Optional.of(new VectorActions(numbers));
            default -> Optional.empty();
        };
    }

    Value subject();

    default Value append(Asked asked) {
        throw Raised.cannotUseAction(asked.subject(), "append");
    }

    default Value insert(Asked asked) {
        throw Raised.cannotUseAction(asked.subject(), "insert");
    }

    default Value clear() {
        throw Raised.cannotUseAction(subject(), "clear");
    }

    default int measureLength() {
        throw Raised.cannotUseAction(subject(), "length?");
    }

    default void takeOutFrom(int oneBasedIndex, int howMany) {
        throw Raised.cannotUseAction(subject(), "remove");
    }

    default void moveItems(int fromIndex, int toIndex, int howMany) {
        throw Raised.cannotUseAction(subject(), "remove");
    }

    default Value remove(long howMany) {
        throw Raised.cannotUseAction(subject(), "remove");
    }

    default Value takeOne() {
        throw Raised.cannotUseAction(subject(), "take");
    }

    default Value takeSeveral(long wanted) {
        throw Raised.cannotUseAction(subject(), "take");
    }

    default Value poke(Value position, Value written) {
        throw Raised.cannotUseAction(subject(), "poke");
    }

    default Value complement() {
        throw Raised.cannotUseAction(subject(), "complement");
    }
}
