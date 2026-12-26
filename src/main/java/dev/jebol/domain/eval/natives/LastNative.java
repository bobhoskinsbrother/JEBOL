package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;

public class LastNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "last";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("value",
                TypesetValue.SERIES.membersAnd(TupleValue.TYPE, GobValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case TupleValue parts -> IntegerValue.of(parts.readOctetAt(parts.segmentCount()));
            case GobValue gob -> gob.head().pick(gob.storageLength());
            case RebolSeries series -> series.pick(series.lengthFromHere());
            case Value anythingElse -> refuseDatatype(anythingElse);
        };
    }
}
