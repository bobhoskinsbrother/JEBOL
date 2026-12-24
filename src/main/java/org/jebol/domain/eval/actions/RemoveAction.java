package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.Actions;
import org.jebol.domain.eval.BitsetActions;
import org.jebol.domain.eval.Comparison;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class RemoveAction extends DefaultNative implements ActionValue {

    private static final Value ONE_ITEM = IntegerValue.of(1);

    @Override
    public String nativeName() {
        return "remove";
    }

    @Override
    public boolean refusesProtectedTarget() {
        return true;
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        Set<Datatype> range = new HashSet<>(listPartLimitTypes());
        range.add(CharacterValue.TYPE);
        return List.of(Parameter.of("series"),
                Parameter.belongTo("part", "count", Set.copyOf(range)),
                Parameter.belongTo("key", "which", Set.of()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("part", "key");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            if (arguments.get(0) instanceof NoneValue nothing) {
                return nothing;
            }
            return removeFrom(arguments.get(0), arguments, refinements);
        };
    }

    private Value removeFrom(Value subject, List<Value> arguments, Set<String> refinements) {
        Optional<Value> key = refinementArgument("key", 0, arguments, refinements);
        return switch (subject) {
            case PortValue queue when queue.findEventQueue().isPresent() ->
                    throw Raised.of(EvaluationFailure.NO_PORT_ACTION,
                            SetWordValue.of(nativeName()));
            case MapValue map -> {
                key.ifPresent(map::remove);
                yield map;
            }
            case BitsetValue members -> {
                members.requireChangeable();
                yield new BitsetActions(members).remove(refinements,
                        refinement -> refinementArgument(refinement, 0, arguments, refinements)
                                .orElseGet(NoneValue::none));
            }
            case RebolSeries series -> removeFromSeries(series, key,
                    refinementArgument("part", 0, arguments, refinements));
            case Value anythingElse -> refuseArgument(anythingElse, "series");
        };
    }

    private Value removeFromSeries(
            RebolSeries series, Optional<Value> key, Optional<Value> part) {
        if (key.isPresent() && series instanceof AnyBlockValue pairs) {
            pairs.removeFirstPairMatching(
                    item -> Comparison.areIdenticallyEqual(item, key.get()));
            return series;
        }
        if (key.isPresent()) {
            throw Raised.of(EvaluationFailure.FEATURE_NA);
        }
        if (series instanceof GobValue gob) {
            return gob.removeChildren(part);
        }
        if (series instanceof ImageValue && part.isPresent()
                && part.get() instanceof ImageValue end && end.storage().wide() == 0) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, end);
        }
        SeriesPart removed = series.partUpTo(part.orElse(ONE_ITEM));
        return Actions.of(removed.start()).orElseThrow().remove(removed.length());
    }
}
