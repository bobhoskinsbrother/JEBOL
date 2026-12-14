package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Encodings;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.host.CharacterSetPort;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.Datatype;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.TagValue;
import org.jebol.domain.value.WordValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.Molder;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.AnyWordValue;

import java.util.List;
import java.util.Set;

public class IconvNative extends EncodingNative {

    private static final String UTF8 = "UTF-8";

    public IconvNative(Encodings encodings) {
        super(encodings);
    }

    @Override
    public String nativeName() {
        return "iconv";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("data", Set.of(BinaryValue.TYPE)),
                Parameter.of("codepage", acceptCodepage()),
                Parameter.belongTo("to", "target", acceptCodepage()));
    }

    private Set<Datatype> acceptCodepage() {
        return Set.of(WordValue.TYPE, IntegerValue.TYPE, TagValue.TYPE, StringValue.TYPE);
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("to");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            CharacterSetPort characterSets = evaluator.ports().characterSets();
            byte[] octets = ((BinaryValue) arguments.getFirst()).octetsFromHere();
            String text = characterSets.decode(octets, findCharacterSetFor(arguments.get(1), characterSets));
            return refinementArgument("to", 0, arguments, refinements)
                    .<Value>map(asked -> {
                        String into = encodings.canonicalCharacterSetName(spell(asked));
                        return into.equalsIgnoreCase(UTF8)
                                ? StringValue.of(text)
                                : BinaryValue.ofBytes(characterSets.encode(text, findCharacterSetFor(asked, characterSets)));
                    })
                    .orElseGet(() -> StringValue.of(text));
        };
    }

    private String findCharacterSetFor(Value asked, CharacterSetPort characterSets) {
        String name = encodings.canonicalCharacterSetName(spell(asked));
        if (!characterSets.has(name)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
        }
        return name;
    }

    private static String spell(Value asked) {
        return switch (asked) {
            case AnyWordValue word -> word.canonical();
            case AnyStringValue text -> text.text();
            default -> Molder.form(asked);
        };
    }
}
