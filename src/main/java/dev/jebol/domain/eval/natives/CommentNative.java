package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.UnsetValue;

import java.util.List;

public class CommentNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "comment";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWhateverComesAlong("value");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> UnsetValue.unset();
    }
}
