package dev.jebol.optional.pngfilter;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

final class FilterNative extends PngFilterNative {

    @Override
    public String nativeName() {
        return "filter";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("data", Set.of(BinaryValue.TYPE)),
                Parameter.of("width", acceptWidth()),
                Parameter.of("type", acceptFilterType()),
                Parameter.belongTo("skip", "bpp", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("skip");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            byte[] data = ((BinaryValue) arguments.get(0)).octetsFromHere();
            int width = readWidthIn(arguments.get(1));
            int filter = readFilterNamedBy(arguments.get(2));
            requireLinesFit(width, data.length, arguments, refinements);
            return BinaryValue.ofBytes(PngFilters.filter(
                    data, width, filter, readBytesPerPixelIn(arguments, refinements)));
        };
    }
}
