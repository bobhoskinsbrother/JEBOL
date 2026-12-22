package org.jebol.domain.eval.actions;

import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.Raised;

import java.util.Set;

final class IntegerRounding {

    private IntegerRounding() {
    }

    static long round(long number, Set<String> refinements, long givenScale) {
        if (givenScale == 0) {
            throw Raised.of(EvaluationFailure.ZERO_DIVIDE);
        }
        long scale = Math.abs(givenScale);
        long size = Math.abs(number);
        long over = Long.remainderUnsigned(size, scale);
        if (over == 0) {
            return number;
        }
        return isRoundedAway(number, refinements, scale)
                ? moveAwayFromZero(number, scale - over)
                : number < 0 ? number + over : number - over;
    }

    private static boolean isRoundedAway(long number, Set<String> refinements, long scale) {
        long size = Math.abs(number);
        long over = Long.remainderUnsigned(size, scale);
        if (refinements.contains("down")) {
            return false;
        }
        if (refinements.contains("floor")) {
            return number < 0;
        }
        if (refinements.contains("ceiling")) {
            return number > 0;
        }
        int fromHalf = Long.compareUnsigned(over, scale - over);
        if (fromHalf != 0) {
            return fromHalf > 0;
        }
        if (refinements.contains("even")) {
            return (Long.divideUnsigned(size, scale) & 1) == 1;
        }
        if (refinements.contains("half-down")) {
            return false;
        }
        return !refinements.contains("half-ceiling") || number > 0;
    }

    private static long moveAwayFromZero(long number, long distance) {
        try {
            return number < 0 ? Math.subtractExact(number, distance) : Math.addExact(number, distance);
        } catch (ArithmeticException tooFar) {
            throw Raised.of(EvaluationFailure.OVERFLOW);
        }
    }
}
