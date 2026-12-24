package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Actions;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class TruncateNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "truncate";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series"),
                Parameter.belongTo("part", "count", listPartLimitTypes()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("part");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case RebolSeries series ->
                    truncate(series, refinementArgument("part", 0, arguments, refinements));
            case Value anythingElse -> refuseDatatype(anythingElse);
        };
    }

    private RebolSeries truncate(RebolSeries series, Optional<Value> limit) {
        int keeping = series.measurePart(limit).length();
        Actions.of(series).orElseThrow().takeOutFrom(1, series.index() - 1);
        RebolSeries kept = series.atIndex(1);
        int dropping = kept.lengthFromHere() - keeping;
        if (dropping > 0) {
            Actions.of(kept).orElseThrow().takeOutFrom(keeping + 1, dropping);
        }
        return kept;
    }
}
