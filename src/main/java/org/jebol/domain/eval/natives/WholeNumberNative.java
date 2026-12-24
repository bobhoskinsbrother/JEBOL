package org.jebol.domain.eval.natives;

import org.jebol.domain.value.ArithmeticNative;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.Value;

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
