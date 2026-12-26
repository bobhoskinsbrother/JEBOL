package dev.jebol.domain.eval;

import dev.jebol.domain.value.*;

import java.util.List;

public final class GobActions extends SeriesActions {

    private final GobValue gob;

    public GobActions(GobValue gob) {
        this.gob = gob;
    }

    @Override
    GobValue held() {
        return gob;
    }

    @Override
    public Value poke(Value position, Value written) {
        GobPath.pokeWhichInsertsRatherThanReplaces(
                gob, gob.index() + Int32.readPosition(position) - 1, written);
        return written;
    }

    @Override
    public void takeOutFrom(int oneBasedIndex, int howMany) {
        gob.storage().removeChildren(oneBasedIndex, howMany);
    }

    @Override
    Value ofSameKindHolding(List<Value> items) {
        return BlockValue.of(items);
    }

    @Override
    public Value clear() {
        gob.storage().removeChildren(gob.findPositionWithinPane(), gob.lengthFromHere());
        return gob;
    }

    @Override
    public Value append(Asked asked) {
        asked.refuseRefinementsThisDatatypeDoesNotServe("append");
        insertChildren(asked.given(), gob.storage().length() + 1);
        return gob;
    }

    @Override
    public Value insert(Asked asked) {
        asked.refuseRefinementsThisDatatypeDoesNotServe("insert");
        insertChildren(asked.given(), gob.findPositionWithinPane());
        return gob;
    }

    Value insertChildren(Value value, int at) {
        gob.storage().insertChildren(at, listChildrenOffered(value));
        return gob;
    }

    private static List<Value> listChildrenOffered(Value value) {
        return switch (value) {
            case GobValue only -> List.of(only);
            case BlockValue block ->
                    block.remaining();
            default -> throw Raised.of(EvaluationFailure.EXPECT_VAL, GobValue.TYPE, value.datatype());
        };
    }
}
