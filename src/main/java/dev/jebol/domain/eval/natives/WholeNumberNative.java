package dev.jebol.domain.eval.natives;

import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;

public abstract class WholeNumberNative extends ArithmeticNative {

    protected long wholeNumberFrom(Value given) {
        return ((IntegerValue) given).magnitude();
    }

    protected long findGreatestDivisorSharedBy(long first, long second) {
        long larger = Math.abs(first);
        long smaller = Math.abs(second);
        while (smaller != 0) {
            long carried = smaller;
            smaller = Long.remainderUnsigned(larger, smaller);
            larger = carried;
        }
        if (larger < 0) {
            throw Raised.of(EvaluationFailure.OVERFLOW);
        }
        return larger;
    }
}
