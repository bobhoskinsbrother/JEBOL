package org.jebol.domain.value;

/**
 * Internal control flow for an error travelling out of evaluation.
 *
 * <p>Never escapes the evaluator: it is caught at the boundary and handed back
 * as an {@code error!} value, because REBOL errors are values a script can
 * catch and a host exception is not.
 *
 * <p>Carries no stack trace. It is not a Java problem being reported, it is a
 * REBOL value being moved, and filling in a trace for every caught error would
 * cost more than it tells anyone.
 */
public final class Raised extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient ErrorValue error;

    public Raised(ErrorValue error) {
        super(error.message(), null, false, false);
        this.error = error;
    }

    public ErrorValue error() {
        return error;
    }

    public static Raised of(EvaluationFailure failure) {
        return new Raised(ErrorValue.of(
                failure.category(), failure.errorId(), failure.description()));
    }

    /**
     * A failure whose subject is a value rather than a word coined from
     * prose, so {@code e/arg1} compares equal to the very thing that
     * offended -- the integer 0 in a parse rule, or the get-word itself.
     */
    public static Raised of(EvaluationFailure failure, Value subject) {
        return new Raised(ErrorValue.of(
                failure.category(), failure.errorId(),
                failure.description() + ": " + Molder.mold(subject),
                subject));
    }

    /**
     * A failure naming two things, which several catalogue entries word with.
     *
     * <p>{@code expect-val: [{expected} :arg1 {not} :arg2]} is the example, and a
     * script reads both: Rebol's own gob test asserts {@code err/arg1 = set-word!}
     * rather than reading the datatype back out of the message.
     */
    public static Raised of(EvaluationFailure failure, Value first, Value second) {
        return new Raised(ErrorValue.of(
                failure.category(), failure.errorId(),
                failure.description() + ": " + Molder.mold(first)
                        + " and " + Molder.mold(second),
                first, second));
    }

    /**
     * A native refusing a datatype it has no rule for, worded as REBOL's
     * own {@code cannot-use} is: the native's name as ARG1 and the datatype
     * that offended as ARG2, so a script reads either without parsing prose.
     */
    public static Raised cannotUse(Value value, String nativeName) {
        return cannotUse(value, nativeName, WordValue.of(nativeName));
    }

    public static Raised cannotUseAction(Value value, String actionName) {
        return cannotUse(value, actionName, SetWordValue.of(actionName));
    }

    public static Raised cannotUse(Value value, NativeValue refusing) {
        return refusing instanceof ActionValue
                ? cannotUseAction(value, refusing.nativeName())
                : cannotUse(value, refusing.nativeName());
    }

    private static Raised cannotUse(Value value, String spelling, AnyWordValue named) {
        return new Raised(ErrorValue.of(
                ErrorCategory.SCRIPT, "cannot-use",
                "cannot use " + spelling + " on "
                        + value.datatype().literalSpelling() + " value",
                named,
                value.datatype()));
    }

    public static Raised notRelatedToAction(Value refused, String actionName) {
        return of(EvaluationFailure.NOT_RELATED, SetWordValue.of(actionName), refused.datatype());
    }

    public static Raised saying(EvaluationFailure failure, String sentence, Value subject) {
        return new Raised(ErrorValue.of(
                failure.category(), failure.errorId(), sentence, subject));
    }

    public static Raised cannotSelect(Value selector) {
        return of(EvaluationFailure.INVALID_PATH, NoneValue.none(), selector);
    }

    public static Raised cannotSet(Value selector) {
        return of(EvaluationFailure.BAD_PATH_SET, NoneValue.none(), selector);
    }

    public static Raised differentKindsOfSet(Value left, Value right) {
        return of(EvaluationFailure.EXPECT_VAL, left.datatype(), right.datatype());
    }

    public static Raised wordHasNoValue(AnyWordValue word) {
        return of(EvaluationFailure.NO_VALUE, WordValue.of(word.spelling()));
    }

    public static Raised wordNotBound(AnyWordValue word) {
        return of(EvaluationFailure.NOT_DEFINED, word);
    }

    public static Raised wordNotBound(String spelling) {
        return of(EvaluationFailure.NOT_DEFINED, WordValue.of(spelling));
    }
}
