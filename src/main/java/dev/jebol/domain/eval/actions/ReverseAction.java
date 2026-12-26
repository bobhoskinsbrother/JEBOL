package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class ReverseAction extends DefaultNative implements ActionValue {

    @Override
    public String nativeName() {
        return "reverse";
    }

    @Override
    public boolean refusesProtectedTarget() {
        return true;
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series"),
                Parameter.belongTo("part", "limit", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("part");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Optional<Value> limit = refinementArgument("part", 0, arguments, refinements);
            return switch (arguments.get(0)) {
                case ImageValue picture -> refuseDatatype(picture);
                case GobValue gob -> gob.reverseChildren();
                case RebolSeries series -> reverseFront(series.clampToTail().measurePart(limit));
                case TupleValue tuple -> tuple.reverseFront(
                        limit.map(Int32::readPosition).orElseGet(tuple::segmentCount));
                case PairValue pair -> pair.reversed();
                case Value anythingElse -> refuseArgument(anythingElse, "series");
            };
        };
    }

    private Value reverseFront(SeriesPart part) {
        return part.start().reverseFront(part.length());
    }
}
