package dev.jebol.domain.eval.natives;

import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

final class FieldEachWalk extends EachWalk {

    private final Value walked;
    private final Context fields;

    FieldEachWalk(Value walked, Context fields) {
        this.walked = walked;
        this.fields = fields;
    }

    @Override
    int length() {
        return fields.slotCount();
    }

    @Override
    int skipRemoved(int at) {
        int reached = at;
        while (reached < length() && fields.slotAt(reached).isHidden()) {
            reached++;
        }
        return reached;
    }

    @Override
    Value readFor(AnyWordValue name, int at, int howManyTaken) {
        return switch (howManyTaken) {
            case 0 -> WordValue.of(fields.slotAt(at).spelling()).bindTo(fields);
            case 1 -> fields.slotAt(at).value();
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, name);
        };
    }

    @Override
    int step(int at, int howManyTaken, boolean isLastName) {
        return howManyTaken == 0 && !isLastName ? at : at + 1;
    }

    @Override
    Value markPlace(int at) {
        return walked;
    }
}
