package org.jebol.domain.value;

public final class CharacterActions {

    private final CharacterValue letter;

    public CharacterActions(CharacterValue letter) {
        this.letter = letter;
    }

    private static final long THIRTY_TWO_BITS = 0xFFFFFFFFL;

    public Value combineWith(Value right, ArithmeticOperation operation) {
        long other = offeredCodepoint(right, operation);
        long codepoint = letter.codepoint();
        long answered = keepThirtyTwoBits(operation.onCodepoints(codepoint, other));
        if (operation.canSubtractOneFromOther() && right instanceof CharacterValue) {
            return IntegerValue.of(answered);
        }
        return CharacterValue.of(requireCodepoint(answered));
    }

    public Value combineBitwise(long other, BitwiseOperation operation) {
        return CharacterValue.of(requireCodepoint(
                keepThirtyTwoBits(operation.onWholeElements(letter.codepoint(), other))));
    }

    private static long keepThirtyTwoBits(long answered) {
        return answered & THIRTY_TWO_BITS;
    }

    private static long truncateToSignedWord(double quantity) {
        return quantity > Integer.MIN_VALUE - 1.0 && quantity < Integer.MAX_VALUE + 1.0
                ? (long) quantity
                : Integer.MIN_VALUE;
    }

    private long offeredCodepoint(Value right, ArithmeticOperation operation) {
        return switch (right) {
            case CharacterValue another -> another.codepoint();
            case IntegerValue whole -> keepThirtyTwoBits(whole.magnitude());
            case DecimalValue fraction -> keepThirtyTwoBits(truncateToSignedWord(fraction.quantity()));
            default -> throw Raised.notRelatedToAction(letter, operation.spelling());
        };
    }

    private static long divide(long codepoint, long other) {
        if (other == 0) {
            throw Raised.of(EvaluationFailure.ZERO_DIVIDE);
        }
        return codepoint / other;
    }

    private static long takeRemainder(long codepoint, long other) {
        if (other == 0) {
            throw Raised.of(EvaluationFailure.ZERO_DIVIDE);
        }
        return codepoint % other;
    }

    static int requireCodepoint(long wanted) {
        if (!CharacterValue.isCharacter(wanted)) {
            throw Raised.of(EvaluationFailure.INVALID_CHAR, IntegerValue.of(wanted));
        }
        return (int) wanted;
    }
}
