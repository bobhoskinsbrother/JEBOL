package dev.jebol.optional.imagenatives;

import dev.jebol.domain.eval.Arithmetic;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

final class ResizeNative extends DefaultNative {

    private static final int DEFAULT_FILTER = 0;

    private static final double NO_BLUR = 1.0;

    private static final double GREATEST_SIDE_COUNTED = Integer.MAX_VALUE;

    @Override
    public String nativeName() {
        return "resize";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("image", Set.of(ImageValue.TYPE)),
                Parameter.of("size",
                        Set.of(PairValue.TYPE, PercentValue.TYPE, IntegerValue.TYPE)),
                Parameter.belongTo("filter", "name", Set.of(WordValue.TYPE, IntegerValue.TYPE)),
                Parameter.belongTo("blur", "factor", TypesetValue.NUMBER.members()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("filter", "blur");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Optional<ResizeFilter> filter = refinementArgument("filter", 0, arguments, refinements)
                    .flatMap(this::readFilter);
            double blur = refinementArgument("blur", 0, arguments, refinements)
                    .map(Arithmetic::asMagnitude)
                    .orElse(NO_BLUR);
            ImageStorage original = ((ImageValue) arguments.get(0)).storage();
            PairValue size = readSize(original, arguments.get(1));
            requirePossibleSize(original, size);
            return new ImageValue(new ImageResampling(
                    original, (int) size.x(), (int) size.y(), filter, blur).resample(), 1);
        };
    }

    private Optional<ResizeFilter> readFilter(Value asked) {
        ResizeFilter[] filters = ResizeFilter.values();
        if (asked instanceof IntegerValue(long place) && place >= DEFAULT_FILTER && place <= filters.length) {
            return place == DEFAULT_FILTER ? Optional.empty() : Optional.of(filters[(int) place - 1]);
        }
        if (asked instanceof AnyWordValue word) {
            Optional<ResizeFilter> named = ResizeFilter.named(word.canonical());
            if (named.isPresent()) {
                return named;
            }
        }
        throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
    }

    private static PairValue readSize(ImageStorage original, Value asked) {
        long wide;
        long high;
        switch (asked) {
            case PairValue(double x, double y) -> {
                wide = roundSide(x);
                high = roundSide(y);
            }
            case PercentValue scale -> {
                wide = roundSide(scale.quantity() * original.wide());
                high = roundSide(scale.quantity() * original.high());
            }
            default -> {
                wide = Int32.read(asked);
                high = 0;
            }
        }
        if (wide < 0 || high < 0 || (wide == 0 && high == 0)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
        }
        if (wide == 0) {
            wide = scaleSide(high, original.wide(), original.high());
        }
        if (high == 0) {
            high = scaleSide(wide, original.high(), original.wide());
        }
        return PairValue.of(wide, high);
    }

    private static long roundSide(double side) {
        return (long) Math.min(Math.floor(side + 0.5), GREATEST_SIDE_COUNTED);
    }

    private static long scaleSide(long given, int toKeep, int against) {
        return against == 0 ? 0 : given * toKeep / against;
    }

    private static void requirePossibleSize(ImageStorage original, PairValue size) {
        if (size.x() == 0 || size.y() == 0 || original.wide() == 0 || original.high() == 0) {
            throw Raised.of(EvaluationFailure.NO_CREATE, SetWordValue.of("image!"));
        }
        if (size.x() > ImageStorage.LONGEST_SIDE || size.y() > ImageStorage.LONGEST_SIDE) {
            throw Raised.of(EvaluationFailure.SIZE_LIMIT, ImageValue.TYPE);
        }
    }
}
