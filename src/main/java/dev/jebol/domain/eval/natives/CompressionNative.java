package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.CompressionRefused;
import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.AnyWordValue;

public abstract class CompressionNative extends EncodingNative {

    protected CompressionNative(Encodings encodings) {
        super(encodings);
    }

    protected String readKnownCompression(Value method, Evaluator evaluator) {
        String asked = ((AnyWordValue) method).canonical();
        if (!evaluator.compressionMethods().isKnown(asked)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, method);
        }
        return asked;
    }

    protected Raised refuseAsBadPress(CompressionRefused refused, Value method) {
        return Raised.of(EvaluationFailure.BAD_PRESS,
                refused.namesMethod() ? method : IntegerValue.of(refused.code()));
    }
}
