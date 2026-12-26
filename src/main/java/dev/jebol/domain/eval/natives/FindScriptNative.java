package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.read.HeaderSearch;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.OptionalInt;
import java.util.Set;

public class FindScriptNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "find-script";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("script", Set.of(BinaryValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            BinaryValue script = (BinaryValue) arguments.get(0);
            OptionalInt header = new HeaderSearch(script.octetsFromHere()).findHeader();
            return header.isPresent()
                    ? script.atIndex(script.index() + header.getAsInt())
                    : NoneValue.none();
        };
    }
}
