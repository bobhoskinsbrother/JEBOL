package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.BitsetActions;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.SeriesSearch;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.BitsetValue;
import dev.jebol.domain.value.Datatype;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.ImageValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.MapValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.TupleValue;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.VectorValue;

import java.util.Collections;
import java.util.List;
import java.util.Set;

public class FindAction extends SeriesSearchAction {

    private static final int LARGEST_ALPHA = 255;

    private static final Set<String> NOT_SERVED_BY_AN_IMAGE =
            Set.of("part", "case", "any", "with", "skip", "last", "reverse");

    @Override
    public String nativeName() {
        return "find";
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("tail", "last", "only", "case", "any", "same", "part",
                "with", "skip", "reverse", "match");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value subject = arguments.get(0);
            Value wanted = arguments.get(1);
            return switch (subject) {
                case NoneValue nothing -> nothing;
                case Value object when object.isAnyObject() ->
                        object.declaresFieldFindCanReachBy(wanted)
                                ? LogicValue.of(true)
                                : NoneValue.none();
                case MapValue map -> map.findStoredKeyLike(wanted, refinements.contains("case"));
                case BitsetValue bitset -> LogicValue.of(new BitsetActions(bitset).holds(
                        wanted, refinements.contains("any"), !refinements.contains("case")));
                case TypesetValue typeset when wanted instanceof Datatype represents ->
                        LogicValue.of(typeset.holds(represents));
                case TypesetValue ignored -> throw Raised.of(EvaluationFailure.INVALID_ARG, wanted);
                case GobValue searched -> findChild(searched, wanted);
                case ImageValue picture -> findPixel(picture, wanted, refinements);
                case VectorValue numbers -> refuseDatatype(numbers);
                case RebolSeries series ->
                        findMatch(series, wanted, arguments, refinements);
                case Value anythingElse -> refuseDatatype(anythingElse);
            };
        };
    }

    private Value findPixel(ImageValue picture, Value wanted, Set<String> refinements) {
        if (picture.atTail()) {
            return NoneValue.none();
        }
        if (!Collections.disjoint(refinements, NOT_SERVED_BY_AN_IMAGE)) {
            throw Raised.of(EvaluationFailure.BAD_REFINES);
        }
        return switch (wanted) {
            case ImageValue ignored -> throw Raised.of(EvaluationFailure.NOT_DONE);
            case BinaryValue ignored -> throw Raised.of(EvaluationFailure.NOT_DONE);
            case IntegerValue(long alpha) when alpha < 0 || alpha > LARGEST_ALPHA ->
                    throw Raised.of(EvaluationFailure.OUT_OF_RANGE, wanted);
            case IntegerValue alpha -> findPixelLike(picture, alpha, refinements);
            case TupleValue colour -> findPixelLike(picture, colour, refinements);
            default -> throw Raised.of(EvaluationFailure.INVALID_TYPE, wanted.datatype());
        };
    }

    private Value findPixelLike(ImageValue picture, Value wanted, Set<String> refinements) {
        return picture.findPixel(wanted, refinements.contains("match"),
                refinements.contains("only"), refinements.contains("tail"));
    }

    private Value findChild(GobValue searched, Value wanted) {
        if (!(wanted instanceof GobValue child)) {
            return NoneValue.none();
        }
        int at = searched.storage().panePosition(child.storage());
        return at == 0 ? NoneValue.none() : searched.atIndex(at);
    }

    private Value findMatch(RebolSeries series, Value wanted, List<Value> arguments,
                            Set<String> refinements) {
        SeriesSearch search = new SeriesSearch(series, wanted, refinements,
                refinementArgument("part", 0, arguments, refinements),
                refinementArgument("skip", 0, arguments, refinements),
                refinementArgument("with", 0, arguments, refinements));
        series.refuseNeedleItCannotHold(wanted, nativeName());
        int found = search.findPosition();
        if (found < 0 || (refinements.contains("match") && found != series.index())) {
            return NoneValue.none();
        }
        return series.atIndex(refinements.contains("tail")
                ? found + search.measureLengthMatchedAt(found)
                : found);
    }
}
