package org.jebol.domain.eval;

import org.jebol.domain.value.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public record Asked(
        Value subject,
        Value given,
        Contribution contribution,
        Value limitAsked,
        Optional<Long> howMuchOfIt,
        int howManyOctets,
        long howManyTimes,
        Set<String> refinementsAsked,
        Optional<Value> partAsked,
        Optional<Value> timesAsked,
        Evaluator evaluator,
        Context context) {

    public int countOctetsWanted() {
        return howManyOctets;
    }

    public List<Value> pickWantedItemsFrom(AnyBlockValue added) {
        return measureHowMuchOf(added, limitAsked)
                .map(count -> {
                    List<Value> whole = added.head().remaining();
                    int here = added.index() - 1;
                    int from = count >= 0 ? here : (int) Math.max(0, here + count);
                    int to = count >= 0
                            ? (int) Math.min(whole.size(), here + count)
                            : here;
                    int start = Math.min(from, whole.size());
                    return whole.subList(start,
                            Math.max(Math.min(to, whole.size()), start));
                })
                .orElseGet(added::remaining);
    }

    public void refuseRefinementsThisDatatypeDoesNotServe(String nativeName) {
        for (String unfinished : List.of("part", "only", "dup")) {
            if (refinementsAsked.contains(unfinished)) {
                throw Raised.of(EvaluationFailure.NOT_DONE);
            }
        }
    }

    public static Asked read(
            Value subject, Value given, Set<String> refinementsAsked,
            Optional<Value> times, Optional<Value> part,
            Evaluator evaluator, Context context) {

        if (subject instanceof MapValue map && !(given instanceof BlockValue)) {
            if (map.isProtected()) {
                throw Raised.of(EvaluationFailure.PROTECTED);
            }
            throw Raised.of(EvaluationFailure.INVALID_ARG, subject);
        }
        times.ifPresent(Asked::refuseCountPastInteger);
        Value limit = part.orElseGet(NoneValue::none);
        Optional<Long> howMuch = subject instanceof ImageValue
                ? Optional.empty()
                : measureHowMuchOf(given, limit);
        Optional<Value> repetitions = subject instanceof ImageValue ? Optional.empty() : times;
        return new Asked(
                subject,
                given,
                Contribution.of(given, howMuch, refinementsAsked.contains("only"), repetitions),
                limit,
                howMuch,
                countOctetsFor(given, limit),
                repetitions.map(count -> Math.max(0, count.asCountOfRepetitions())).orElse(1L),
                refinementsAsked,
                part,
                times,
                evaluator,
                context);
    }

    static void refuseCountPastInteger(Value times) {
        if (times instanceof IntegerValue(long count) && count != (int) count) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, times);
        }
    }

    private static int countOctetsFor(Value given, Value limit) {
        if (limit instanceof IntegerValue(long magnitude)) {
            return (int) magnitude;
        }
        if (limit instanceof RebolSeries upTo
                && given instanceof RebolSeries from
                && from.sharesStorageWith(upTo)) {
            return Math.abs(upTo.index() - from.index());
        }
        return SeriesContents.EVERY_ONE;
    }

    private static Optional<Long> measureHowMuchOf(Value given, Value limit) {
        if (limit instanceof IntegerValue(long magnitude)) {
            if (magnitude > Integer.MAX_VALUE || magnitude < Integer.MIN_VALUE) {
                throw Raised.of(EvaluationFailure.OUT_OF_RANGE, limit);
            }
            return Optional.of(magnitude);
        }
        if (limit instanceof DecimalValue fraction) {
            return Optional.of((long) Comparison.asDouble(fraction));
        }
        if (limit instanceof AnyDecimalValue || limit instanceof PairValue) {
            throw Raised.of(EvaluationFailure.INVALID_PART, limit);
        }
        if (limit instanceof RebolSeries upTo) {
            if (!(given instanceof RebolSeries from)
                    || from.datatype() != upTo.datatype()
                    || !from.sharesStorageWith(upTo)) {
                throw Raised.of(EvaluationFailure.INVALID_PART, limit);
            }
            return Optional.of((long) (upTo.index() - from.index()));
        }
        return Optional.empty();
    }
}
