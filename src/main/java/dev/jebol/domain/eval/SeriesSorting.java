package dev.jebol.domain.eval;

import dev.jebol.domain.value.Protection;
import dev.jebol.domain.value.BinaryStorage;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyFunctionValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.CharacterValue;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.SetWordValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.TextOrder;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.VectorValue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class SeriesSorting {

    private final Evaluator evaluator;
    private final Optional<Value> comparator;
    private final boolean mindingCase;
    private final boolean reversed;
    private final boolean wholeRecord;
    private final boolean unstably;

    public SeriesSorting(Evaluator evaluator, Optional<Value> comparator, boolean mindingCase,
            boolean reversed, boolean wholeRecord, boolean unstably) {
        this.evaluator = evaluator;
        this.comparator = comparator;
        this.mindingCase = mindingCase;
        this.reversed = reversed;
        this.wholeRecord = wholeRecord;
        this.unstably = unstably;
    }

    public VectorValue sortFront(VectorValue vector, int howMany) {
        int sorting = Math.max(0, howMany);
        long[] front = new long[sorting];
        for (int at = 0; at < sorting; at++) {
            front[at] = vector.storage().at(vector.index() + at);
        }
        VectorQuery.sortAscending(vector.kind(), front);
        for (int at = 0; at < sorting; at++) {
            vector.storage().set(vector.index() + at,
                    reversed ? front[sorting - 1 - at] : front[at]);
        }
        return vector;
    }

    private void checkTextComparator(RebolSeries series, AnyFunctionValue asked) {
        Value compared = series instanceof BinaryValue ? series
                : wholeRecord ? StringValue.of("")
                : CharacterValue.of(0);
        checkComparatorArgument(series, asked, compared, 0);
        checkComparatorArgument(series, asked, compared, 1);
    }

    public Value sort(RebolSeries series, int stride, int howMany) {
        if (!(series instanceof AnyBlockValue)
                && comparator.isPresent() && comparator.get() instanceof AnyFunctionValue asked) {
            checkTextComparator(series, asked);
        }
        int step = Math.max(1, stride);
        List<Value> items = series.listItems().subList(0, Math.min(howMany, series.listItems().size()));
        List<List<Value>> records = new ArrayList<>();
        Map<List<Value>, Integer> whereEachRecordBegan = new IdentityHashMap<>();
        for (int at = 0; at + step <= items.size(); at += step) {
            List<Value> record = List.copyOf(items.subList(at, at + step));
            whereEachRecordBegan.put(record, at);
            records.add(record);
        }
        Comparator<List<Value>> ordering = (left, right) -> {
            int order = wholeRecord && comparator.filter(AnyFunctionValue.class::isInstance).isEmpty()
                    ? compareWholeRecords(left, right, series)
                    : compareRecords(left, right, series);
            return reversed ? -order : order;
        };
        if (unstably) {
            SymmetryPartitionSort.sort(records, ordering);
        } else {
            StableMergeSort.sort(records, ordering);
        }
        if (series instanceof AnyBlockValue block) {
            putRecordsBackWithTheirMarks(block, records, whereEachRecordBegan, step);
            return series;
        }
        List<Value> ordered = records.stream().flatMap(List::stream).collect(Lists.snapshot());
        for (int at = 0; at < ordered.size(); at++) {
            if (series instanceof AnyStringValue text
                    && ordered.get(at) instanceof CharacterValue(int codepoint)) {
                text.storage().set(text.index() + at, codepoint);
            } else if (series instanceof BinaryValue(BinaryStorage storage, int index)
                    && ordered.get(at) instanceof IntegerValue(long magnitude)) {
                storage.set(index + at, (int) magnitude);
            }
        }
        return series;
    }

    private void putRecordsBackWithTheirMarks(AnyBlockValue block, List<List<Value>> records,
                                              Map<List<Value>, Integer> whereEachRecordBegan, int step) {
        List<Boolean> marksBefore = new ArrayList<>(records.size() * step);
        for (int at = 0; at < records.size() * step; at++) {
            marksBefore.add(block.storage().breaksLineAt(block.index() + at));
        }
        int landing = 0;
        for (List<Value> record : records) {
            int cameFrom = whereEachRecordBegan.get(record);
            for (int within = 0; within < record.size(); within++) {
                block.storage().set(block.index() + landing, record.get(within));
                block.storage().setLineBreakAt(block.index() + landing,
                        marksBefore.get(cameFrom + within));
                landing++;
            }
        }
    }

    private int compareRecords(List<Value> left, List<Value> right, RebolSeries series) {
        if (comparator.isEmpty()) {
            return compareItems(Lists.first(left), Lists.first(right), series);
        }
        Value asked = comparator.get();
        if (asked instanceof IntegerValue column) {
            return compareByColumns(left, right, List.of(column));
        }
        if (asked instanceof AnyBlockValue columns) {
            return compareByColumns(left, right, columns.remaining());
        }
        return wholeRecord
                ? askComparatorOtherWayRound(series, asked,
                        convertRecordToSeriesValue(series, left), convertRecordToSeriesValue(series, right))
                : askComparatorOtherWayRound(series, asked,
                        convertToCharacterValueOrReturnInput(series, Lists.first(left)),
                        convertToCharacterValueOrReturnInput(series, Lists.first(right)));
    }

    private int compareItems(Value left, Value right, RebolSeries series) {
        return series instanceof AnyStringValue
                && left instanceof CharacterValue(int one) && right instanceof CharacterValue(int other)
                ? TextOrder.compare(one, other, mindingCase)
                : Comparison.compareForSorting(left, right, mindingCase);
    }

    private static void checkComparatorArgument(
            RebolSeries series, Value comparator, Value given, int position) {
        CallbackArgument.findParameterRefusing(given, position, comparator).ifPresent(parameter -> {
            throw new Raised(ErrorValue.of(
                    EvaluationFailure.EXPECT_ARG.category(),
                    EvaluationFailure.EXPECT_ARG.errorId(),
                    EvaluationFailure.EXPECT_ARG.description(),
                    comparator.datatype(), parameter, describeType(series, given)));
        });
    }

    private static Value describeType(RebolSeries series, Value given) {
        return series instanceof AnyBlockValue
                ? given.datatype()
                : SetWordValue.of(Molder.form(given.datatype()));
    }

    private Value convertRecordToSeriesValue(RebolSeries series, List<Value> record) {
        if (series instanceof BinaryValue) {
            int[] octets = new int[record.size()];
            for (int at = 0; at < record.size(); at++) {
                octets[at] = (int) ((IntegerValue) record.get(at)).magnitude();
            }
            return BinaryValue.of(octets);
        }
        if (series instanceof AnyStringValue) {
            StringBuilder characters = new StringBuilder();
            for (Value element : record) {
                characters.appendCodePoint(((CharacterValue) element).codepoint());
            }
            return StringValue.of(characters.toString());
        }
        AnyBlockValue lent = BlockValue.of(record);
        lent.storage().changeProtection(Protection.PROTECTED);
        return lent;
    }

    private Value convertToCharacterValueOrReturnInput(RebolSeries series, Value element) {
        return series instanceof BinaryValue && element instanceof IntegerValue(long magnitude)
                ? CharacterValue.of((int) magnitude)
                : element;
    }

    private int compareWholeRecords(List<Value> left, List<Value> right, RebolSeries series) {
        for (int at = 0; at < Math.min(left.size(), right.size()); at++) {
            int order = compareItems(left.get(at), right.get(at), series);
            if (order != 0) {
                return order;
            }
        }
        return Integer.compare(left.size(), right.size());
    }

    private int compareByColumns(List<Value> left, List<Value> right, List<Value> columns) {
        for (Value asked : columns) {
            if (!(asked instanceof IntegerValue(long magnitude))) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
            }
            int at = (int) magnitude - 1;
            if (at < 0 || at >= left.size() || at >= right.size()) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
            }
            int ordering = Comparison.compareForSorting(left.get(at), right.get(at), mindingCase);
            if (ordering != 0) {
                return ordering;
            }
        }
        return 0;
    }

    private int askComparatorOtherWayRound(RebolSeries series, Value asked, Value left, Value right) {
        if (series instanceof AnyBlockValue) {
            checkComparatorArgument(series, asked, right, 0);
            checkComparatorArgument(series, asked, left, 1);
        }
        Value answer = evaluator.applyUnchecked(asked, List.of(right, left));
        if (answer instanceof LogicValue(boolean truth)) {
            return truth ? 1 : -1;
        }
        if (answer instanceof IntegerValue || answer instanceof DecimalValue) {
            int sign = (int) Math.signum(Comparison.asDouble(answer));
            return series instanceof AnyBlockValue ? sign : -sign;
        }
        return -1;
    }
}
