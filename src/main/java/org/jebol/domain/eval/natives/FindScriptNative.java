package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.read.HeaderSearch;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.Parameter;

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
