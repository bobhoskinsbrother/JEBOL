package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.CharacterValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class DehexNative extends PercentEncodingNative {

    public DehexNative(Encodings encodings) {
        super(encodings);
    }

    @Override
    public String nativeName() {
        return "dehex";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("value", acceptAnyStringOr(BinaryValue.TYPE)),
                Parameter.belongTo("escape", "char", Set.of(CharacterValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("escape", "uri");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value value = arguments.get(0);
            return asSameKindAs(value, encodings.percentDecode(
                    value.asOctets(),
                    escapeIn(arguments, refinements),
                    refinements.contains("uri")));
        };
    }
}
