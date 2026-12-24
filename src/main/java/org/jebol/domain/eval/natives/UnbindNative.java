package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class UnbindNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "unbind";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("word", TypesetValue.ANY_WORD.membersAnd(BlockValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("deep");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                unbind(arguments.get(0), refinements.contains("deep"));
    }

    private Value unbind(Value value, boolean deeply) {
        if (value instanceof AnyWordValue word) {
            return word.bindTo(Context.unbound());
        }
        return value instanceof AnyBlockValue block ? block.unbindInPlace(deeply) : value;
    }
}
