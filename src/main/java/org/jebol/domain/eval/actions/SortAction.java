package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.SeriesSorting;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class SortAction extends DefaultNative implements ActionValue {

    private static final int EACH_ITEM_ON_ITS_OWN = 1;

    @Override
    public String nativeName() {
        return "sort";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series", TypesetValue.SERIES.members()),
                Parameter.belongTo("skip", "size", Set.of(IntegerValue.TYPE)),
                Parameter.belongTo("compare", "comparator", Set.of()),
                Parameter.belongTo("part", "count", listPartLimitTypes()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("case", "compare", "skip", "reverse", "all", "part", "unstable");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            if (!(arguments.get(0) instanceof RebolSeries given)
                    || arguments.get(0) instanceof ImageValue) {
                return refuseDatatype(arguments.get(0));
            }
            Optional<Value> comparator = refinementArgument("compare", 0, arguments, refinements);
            Optional<Value> partCount = refinementArgument("part", 0, arguments, refinements);
            RebolSeries series = startOfPart(given, partCount);
            Optional<Value> measuredFromGiven = partCount.map(part -> IntegerValue.of(given.countUpTo(part)));
            SeriesSorting sorting = new SeriesSorting(evaluator, comparator,
                    refinements.contains("case"), refinements.contains("reverse"),
                    refinements.contains("all"),
                    refinements.contains("unstable") || series instanceof BinaryValue);
            if (series instanceof VectorValue vector) {
                refuseRecordsInVector(refinements);
                return sorting.sortFront(vector, countHowManyOf(vector, measuredFromGiven));
            }
            int howMany = Math.max(0, countHowManyOf(series, measuredFromGiven));
            if (howMany <= 1) {
                return series;
            }
            int stride = refinementArgument("skip", 0, arguments, refinements)
                    .map(size -> (int) ((IntegerValue) size).magnitude())
                    .orElse(EACH_ITEM_ON_ITS_OWN);
            requireSortable(series, refinements, howMany, stride, comparator);
            if (comparator.isPresent() && comparator.get() instanceof AnyBlockValue columns) {
                refuseColumns(series, columns, stride, refinements.contains("all"));
            }
            return sorting.sort(series, stride, howMany);
        };
    }

    private static RebolSeries startOfPart(RebolSeries given, Optional<Value> partCount) {
        return partCount.filter(part -> part instanceof RebolSeries upTo
                        && given.sharesStorageWith(upTo) && upTo.index() < given.index())
                .map(RebolSeries.class::cast)
                .orElse(given);
    }

    private int countHowManyOf(RebolSeries series, Optional<Value> partCount) {
        return partCount.map(series::countUpTo)
                .map(count -> (int) Math.min(count, series.lengthFromHere()))
                .orElse(series.lengthFromHere());
    }

    private void refuseRecordsInVector(Set<String> refinements) {
        if (refinements.contains("skip") || refinements.contains("compare")) {
            throw Raised.of(EvaluationFailure.FEATURE_NA);
        }
    }

    private void requireSortable(RebolSeries series, Set<String> refinements, int howMany, int stride,
                                 Optional<Value> comparator) {
        if (refinements.contains("skip")
                && (stride < 1 || stride > howMany || howMany % stride != 0)) {
            throw Raised.of(series instanceof AnyBlockValue
                    ? EvaluationFailure.OUT_OF_RANGE
                    : EvaluationFailure.INVALID_ARG, IntegerValue.of(stride));
        }
        if (comparator.isPresent()
                && comparator.get() instanceof IntegerValue(long magnitude)
                && (!refinements.contains("skip") || magnitude < 1 || magnitude > stride)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, comparator.get());
        }
        if (refinements.contains("all")
                && comparator.isPresent()
                && !(comparator.get() instanceof AnyFunctionValue)
                && !(comparator.get() instanceof AnyBlockValue)) {
            throw Raised.of(EvaluationFailure.BAD_REFINES);
        }
    }

    private static void refuseColumns(
            RebolSeries series, AnyBlockValue columns, int stride, boolean comparesWholeRecords) {
        if (!(series instanceof AnyBlockValue)) {
            throw Raised.of(EvaluationFailure.FEATURE_NA);
        }
        if (comparesWholeRecords && stride > 1) {
            return;
        }
        for (Value column : columns.remaining()) {
            if (!(column instanceof IntegerValue(long offset)) || offset < 1 || offset > stride) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, column);
            }
        }
    }
}
