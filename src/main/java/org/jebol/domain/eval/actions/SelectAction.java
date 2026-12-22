package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.SeriesSearch;
import org.jebol.domain.value.ImageValue;
import org.jebol.domain.value.MapValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.VectorValue;
import org.jebol.domain.value.AnyWordValue;

import java.util.List;
import java.util.Set;

public class SelectAction extends SeriesSearchAction {

    @Override
    public String nativeName() {
        return "select";
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("case", "skip", "any", "only", "last", "part", "same", "with",
                "reverse");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> select(arguments, refinements);
    }

    private Value select(List<Value> arguments, Set<String> refinements) {
        Value subject = arguments.get(0);
        Value wanted = arguments.get(1);
        return switch (subject) {
            case MapValue map -> map.select(wanted, refinements.contains("case"));
            case VectorValue numbers -> refuseDatatype(numbers);
            case ImageValue picture -> refuseDatatype(picture);
            case NoneValue nothing -> nothing;
            case Value object when object.isAnyObject() -> readFieldWanted(object, wanted);
            case RebolSeries series -> {
                series.refuseNeedleItCannotHold(wanted, nativeName());
                yield findItemAfterMatch(series, wanted, arguments, refinements);
            }
            case Value anythingElse -> refuseDatatype(anythingElse);
        };
    }

    private Value readFieldWanted(Value object, Value wanted) {
        if (!object.declaresFieldFindCanReachBy(wanted)) {
            return NoneValue.none();
        }
        return object.readFieldValue(((AnyWordValue) wanted).canonical());
    }

    private Value findItemAfterMatch(
            RebolSeries series, Value wanted, List<Value> arguments, Set<String> refinements) {
        SeriesSearch search = new SeriesSearch(series, wanted, refinements,
                refinementArgument("part", 0, arguments, refinements),
                refinementArgument("skip", 0, arguments, refinements),
                refinementArgument("with", 0, arguments, refinements));
        int found = search.findPosition();
        if (found < 0) {
            return NoneValue.none();
        }
        int after = found - 1 + search.measureLengthMatchedAt(found);
        return after >= search.end()
                ? NoneValue.none()
                : series.head().listItems().get(after);
    }
}
