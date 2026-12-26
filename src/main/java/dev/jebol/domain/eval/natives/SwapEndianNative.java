package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.SeriesPart;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class SwapEndianNative extends EncodingNative {

    private static final Set<Long> WIDTHS_IT_SWAPS = Set.of(2L, 4L, 8L);

    private static final IntegerValue TWO_BYTES_UNLESS_ASKED = IntegerValue.of(2);

    public SwapEndianNative(Encodings encodings) {
        super(encodings);
    }

    @Override
    public String nativeName() {
        return "swap-endian";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("value", Set.of(BinaryValue.TYPE)),
                Parameter.belongTo("width", "bytes", Set.of(IntegerValue.TYPE)),
                Parameter.belongTo("part", "range", acceptCountOrPosition()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("width", "part");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            BinaryValue bytes = (BinaryValue) arguments.get(0);
            SeriesPart part = bytes.measurePart(refinementArgument("part", 0, arguments, refinements));
            if (part.length() > 0) {
                swapFront(bytes, part.length(), readWidthItSwaps(
                        refinementArgument("width", 0, arguments, refinements).orElse(TWO_BYTES_UNLESS_ASKED)));
            }
            return part.start();
        };
    }

    private void swapFront(BinaryValue bytes, int howMany, int width) {
        byte[] octets = bytes.octetsFromHere();
        int reach = Math.min(howMany, octets.length);
        encodings.swapEndian(octets, reach - reach % width, width);
        for (int at = 0; at < reach; at++) {
            bytes.storage().set(bytes.index() + at, octets[at] & 0xFF);
        }
    }

    private int readWidthItSwaps(Value asked) {
        long width = ((IntegerValue) asked).magnitude();
        if (!WIDTHS_IT_SWAPS.contains(width)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
        }
        return (int) width;
    }
}
