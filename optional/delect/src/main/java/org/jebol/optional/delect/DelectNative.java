package org.jebol.optional.delect;

import org.jebol.domain.eval.Delect;
import org.jebol.domain.eval.DialectArguments;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

final class DelectNative extends DefaultNative {

    private static final int WHERE_SEARCHED_OBJECTS_ARRIVE = 3;

    @Override
    public String nativeName() {
        return "delect";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("dialect", Set.of(ObjectValue.TYPE)),
                Parameter.of("input", Set.of(BlockValue.TYPE)),
                Parameter.of("output", Set.of(BlockValue.TYPE)),
                Parameter.belongTo("in", "where", Set.of(BlockValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("in", "all");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            arguments.get(2).requireChangeable();
            return Delect.read(
                    (ObjectValue) arguments.get(0),
                    (AnyBlockValue) arguments.get(1),
                    (AnyBlockValue) arguments.get(2),
                    refinements.contains("all"),
                    DialectArguments.evaluatedBy(evaluator, context, refinements.contains("in")
                            ? ((AnyBlockValue) arguments.get(WHERE_SEARCHED_OBJECTS_ARRIVE)).remaining()
                            : List.of()));
        };
    }
}
