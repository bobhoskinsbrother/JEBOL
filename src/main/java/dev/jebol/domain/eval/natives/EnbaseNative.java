package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

public class EnbaseNative extends BinaryBaseNative {

    public EnbaseNative(Encodings encodings) {
        super(encodings);
    }

    @Override
    public String nativeName() {
        return "enbase";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("value", acceptAnyStringOr(BinaryValue.TYPE, IntegerValue.TYPE)),
                Parameter.of("base", Set.of(IntegerValue.TYPE)),
                Parameter.belongTo("part", "limit", acceptAnyStringOr(BinaryValue.TYPE, IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("url", "part", "flat");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value value = arguments.get(0);
            byte[] octets = readOctetsToEncode(value, arguments, refinements);
            if (octets.length == 0 && refinements.contains("part")) {
                return StringValue.of("");
            }
            int base = readKnownBase(arguments, refinements);
            String encoded = encodeOrRefuse(value, octets, base, refinements.contains("url"));
            return StringValue.of(refinements.contains("flat")
                    ? encoded
                    : encodings.breakIntoLines(encoded, base, octets.length));
        };
    }

    @Override
    Raised refuseUnknownBase(List<Value> arguments, Set<String> refinements) {
        return Raised.of(EvaluationFailure.INVALID_ARG, arguments.get(1));
    }

    private byte[] readOctetsToEncode(Value value, List<Value> arguments, Set<String> refinements) {
        if (value instanceof IntegerValue number) {
            byte[] octets = number.asFewOctetsAsHoldIt();
            return countHowManyWanted(value, arguments, refinements)
                    .map(count -> Arrays.copyOf(octets, Math.clamp(count, 0, octets.length)))
                    .orElse(octets);
        }
        return readUnitsAskedFor(value, arguments, refinements);
    }

    private String encodeOrRefuse(Value value, byte[] octets, int base, boolean urlSafe) {
        try {
            return encodings.enbase(octets, base, urlSafe);
        } catch (ArithmeticException tooWideForNumber) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, value);
        }
    }
}
