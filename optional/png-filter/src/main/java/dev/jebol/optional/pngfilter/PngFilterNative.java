package dev.jebol.optional.pngfilter;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.Datatype;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

abstract class PngFilterNative extends DefaultNative {

    private static final int NO_FILTER = 0;

    private static final int FIRST_NAMED_FILTER = 1;

    private static final int ONE_BYTE_PER_PIXEL = 1;

    protected Set<Datatype> acceptWidth() {
        return TypesetValue.NUMBER.members();
    }

    protected Set<Datatype> acceptFilterType() {
        return Set.of(IntegerValue.TYPE, WordValue.TYPE);
    }

    protected int readFilterNamedBy(Value asked) {
        return switch (asked) {
            case IntegerValue(long magnitude) -> Math.clamp((int) magnitude, NO_FILTER, findLastFilter());
            case AnyWordValue word when PngFilters.NAMES.contains(word.canonical()) ->
                    PngFilters.NAMES.indexOf(word.canonical()) + FIRST_NAMED_FILTER;
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
        };
    }

    private int findLastFilter() {
        return PngFilters.NAMES.size();
    }

    protected int readWidthIn(Value asked) {
        return (int) Comparison.asDouble(asked);
    }

    protected int readBytesPerPixelIn(List<Value> arguments, Set<String> refinements) {
        return findBytesPerPixelAsked(arguments, refinements)
                .map(asked -> (int) ((IntegerValue) asked).magnitude())
                .orElse(ONE_BYTE_PER_PIXEL);
    }

    private Optional<Value> findBytesPerPixelAsked(List<Value> arguments, Set<String> refinements) {
        return refinementArgument("skip", 0, arguments, refinements);
    }

    protected void requireLinesFit(int lineLength, int length, List<Value> arguments,
                                   Set<String> refinements) {

        if (lineLength <= 1 || lineLength > length) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, arguments.get(1));
        }
        int bytesPerPixel = readBytesPerPixelIn(arguments, refinements);
        if (bytesPerPixel < 1 || bytesPerPixel > lineLength) {
            throw Raised.of(EvaluationFailure.INVALID_ARG,
                    findBytesPerPixelAsked(arguments, refinements).orElseThrow());
        }
    }
}
