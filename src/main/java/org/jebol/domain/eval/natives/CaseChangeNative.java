package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public abstract class CaseChangeNative extends DefaultNative {

    abstract int change(int codepoint);

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("string", TypesetValue.ANY_STRING.membersAnd(CharacterValue.TYPE)),
                Parameter.belongTo("part", "length",
                        TypesetValue.NUMBER.membersAnd(TypesetValue.ANY_STRING.members().toArray(Datatype[]::new))));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("part");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case CharacterValue letter -> CharacterValue.of(change(letter.codepoint()));
            case AnyStringValue text -> changePart(text,
                    text.measurePart(refinementArgument("part", 0, arguments, refinements)));
            case Value anythingElse -> refuseDatatype(anythingElse);
        };
    }

    private String changeText(String text) {
        StringBuilder changed = new StringBuilder();
        text.codePoints().map(this::change).forEach(changed::appendCodePoint);
        return changed.toString();
    }

    private Value changePart(AnyStringValue text, SeriesPart part) {
        ((AnyStringValue) part.start()).rewriteFront(part.length(), this::changeText);
        return text;
    }
}
