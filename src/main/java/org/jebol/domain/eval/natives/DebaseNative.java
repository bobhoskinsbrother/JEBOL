package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Encodings;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class DebaseNative extends BinaryBaseNative {

    public DebaseNative(Encodings encodings) {
        super(encodings);
    }

    @Override
    public String nativeName() {
        return "debase";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("value", acceptAnyStringOr(BinaryValue.TYPE)),
                Parameter.of("base", Set.of(IntegerValue.TYPE)),
                Parameter.belongTo("part", "limit", acceptAnyStringOr(BinaryValue.TYPE, IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("url", "part");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value value = arguments.get(0);
            String text = textWithinAnyPart(value, arguments, refinements);
            if (refinements.contains("part") && text.isEmpty()) {
                return BinaryValue.ofBytes(new byte[0]);
            }
            int base = readKnownBase(arguments);
            try {
                return BinaryValue.ofBytes(encodings.debase(text, base, refinements.contains("url")));
            } catch (IllegalArgumentException malformed) {
                throw Raised.of(EvaluationFailure.INVALID_DATA, value);
            }
        };
    }

    @Override
    Raised refuseUnknownBase(List<Value> arguments) {
        return Raised.of(EvaluationFailure.INVALID_DATA, arguments.get(0));
    }
}
