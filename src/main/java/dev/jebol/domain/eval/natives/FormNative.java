package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.StringValue;

import java.util.List;

public class FormNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "form";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAnyType("value");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                StringValue.of(Molder.form(arguments.get(0)));
    }
}
