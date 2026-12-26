package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class IsNewLineNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "new-line?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("position", Set.of(BlockValue.TYPE, ParenValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            AnyBlockValue block = (AnyBlockValue) arguments.get(0);
            return LogicValue.of(block.storage().breaksLineAt(block.index()));
        };
    }
}
