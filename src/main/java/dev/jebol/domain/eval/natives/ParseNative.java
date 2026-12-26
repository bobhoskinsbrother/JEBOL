package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.parse.Parser;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class ParseNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "parse";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("input", TypesetValue.SERIES.members()),
                Parameter.of("rules", Set.of(BlockValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("case");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(1)) {
            case AnyBlockValue rules -> Parser.parseOver(
                            evaluator, context, arguments.get(0), refinements.contains("case"))
                    .answerFor(rules);
            case Value other -> refuseArgument(other, "rules");
        };
    }
}
