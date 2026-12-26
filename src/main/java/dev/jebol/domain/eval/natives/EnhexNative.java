package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.BitsetValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.CharacterValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;

public class EnhexNative extends PercentEncodingNative {

    public EnhexNative(Encodings encodings) {
        super(encodings);
    }

    @Override
    public String nativeName() {
        return "enhex";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("value", acceptAnyStringOr(BinaryValue.TYPE)),
                Parameter.belongTo("escape", "char", Set.of(CharacterValue.TYPE)),
                Parameter.belongTo("except", "unescaped", Set.of(BitsetValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("escape", "except", "uri");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value value = arguments.get(0);
            return asSameKindAs(value, encodings.percentEncode(
                    value.asOctets(),
                    chooseWhatIsLeftUnescaped(value, arguments, refinements),
                    escapeIn(arguments, refinements),
                    refinements.contains("uri")));
        };
    }

    private IntPredicate chooseWhatIsLeftUnescaped(Value value, List<Value> arguments, Set<String> refinements) {
        return refinementArgument("except", 0, arguments, refinements)
                .<IntPredicate>map(asked -> octet -> encodings.setHolds((BitsetValue) asked, octet))
                .orElseGet(() -> keepsItsSeparators(value)
                        ? encodings::isKeptByUri
                        : encodings::isKeptByUriComponent);
    }

    private boolean keepsItsSeparators(Value value) {
        return value instanceof AnyStringValue text && text.isALocation();
    }
}
