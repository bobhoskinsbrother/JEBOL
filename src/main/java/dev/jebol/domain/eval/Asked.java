package dev.jebol.domain.eval;

import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public record Asked(
        Value subject,
        Value given,
        Contribution contribution,
        int howManyTimes,
        Set<String> refinementsAsked,
        Optional<Value> partAsked,
        Optional<Value> timesAsked,
        Evaluator evaluator,
        Context context) {

    private static final int ONCE = 1;

    public List<Value> pickWantedItemsFrom(AnyBlockValue added) {
        SeriesPart part = added.measurePart(partAsked);
        return ((AnyBlockValue) part.start()).remaining().subList(0, part.length());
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
        boolean measuresItsOwn = subject instanceof ImageValue || subject instanceof GobValue;
        if (!measuresItsOwn) {
            times.ifPresent(Asked::refuseWholeNumberPastInteger);
        }
        Optional<Long> howMuch = measuresItsOwn ? Optional.empty() : countStepsWithin(given, part);
        int repetitions = measuresItsOwn ? ONCE : times.map(Int32::read).orElse(ONCE);
        return new Asked(
                subject,
                given,
                Contribution.of(given, howMuch, refinementsAsked.contains("only"), repetitions),
                Math.max(0, repetitions),
                refinementsAsked,
                part,
                times,
                evaluator,
                context);
    }

    static void refuseWholeNumberPastInteger(Value times) {
        if (times instanceof IntegerValue) {
            Int32.read(times);
        }
    }

    private static Optional<Long> countStepsWithin(Value given, Optional<Value> part) {
        return part.filter(limit -> !(limit instanceof NoneValue))
                .map(limit -> given instanceof RebolSeries from
                        ? from.countStepsUpTo(limit)
                        : countUnits(limit));
    }

    private static long countUnits(Value limit) {
        if (limit instanceof IntegerValue || limit instanceof DecimalValue) {
            return Int32.read(limit);
        }
        throw Raised.of(EvaluationFailure.INVALID_PART, limit);
    }
}
