package dev.jebol.domain.eval;

import dev.jebol.domain.value.*;

/**
 * Reading and writing a vector through a path.
 *
 * <p>A number selects an element and a word asks a question, and the two
 * differ in more than what they answer. Reading past either end gives none;
 * writing there is an error. A zero selects nothing in both directions but
 * reads as none and writes as out of range.
 *
 * <p>A negative number counts back from where the value points rather than
 * from the tail, which is the one thing about {@code PD_Vector} that surprises:
 * {@code pick (skip v 2) -1} is the element before the one skip landed on.
 */
public final class VectorPath {

    private VectorPath() {
    }

    public static Value read(VectorValue vector, Value selector) {
        if (selector instanceof WordValue asked) {
            return VectorQuery.readField(vector, asked.canonical())
                    .orElseThrow(() -> Raised.cannotSelect(asked));
        }
        if (!isPosition(selector)) {
            throw Raised.of(EvaluationFailure.INVALID_PATH, vector, selector);
        }
        return vector.pick(Int32.read(selector));
    }

    public static void write(VectorValue vector, Value selector, Value written) {
        if (!isPosition(selector)) {
            throw Raised.of(selector instanceof WordValue
                    ? EvaluationFailure.BAD_PATH_SET
                    : EvaluationFailure.INVALID_PATH, vector, selector);
        }
        int chosen = vector.findPlaceCounted(Int32.read(selector));
        if (chosen == RebolSeries.NO_PLACE) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE);
        }
        try {
            vector.storage().set(chosen, encodeForStorage(vector.kind(), written));
        } catch (ProtectedFromChange locked) {
            throw Raised.of(EvaluationFailure.PROTECTED);
        }
    }

    /** A number reduced to what this vector holds, or an error a script can catch. */
    public static long encodeForStorage(VectorKind kind, Value written) {
        try {
            return kind.encodeForStorage(written);
        } catch (IllegalArgumentException notNumber) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, written);
        }
    }

    static boolean isPosition(Value selector) {
        return selector instanceof IntegerValue || selector instanceof DecimalValue;
    }
}
