package dev.jebol.domain.value;

import java.util.List;

import java.util.function.ToLongFunction;
import java.util.Optional;

/** {@code true} or {@code false}. The only value whose truth is its content. */
public record LogicValue(boolean truth) implements Value {

    public static final Datatype TYPE = new Datatype("logic") {

        @Override
        public Value construct(List<Value> contents, Construction construction) {
            if (!(Lists.first(contents) instanceof IntegerValue(long number))) {
                throw refuseConstruction(contents);
            }
            return LogicValue.of(number != 0);
        }

        @Override
        protected void refuseToBuildSomethingOutOfNothing(Value from) {
        }

        @Override
        protected Value build(Conversion asking, Value from, Maker maker) {
            return LogicValue.of(from.isTruthy()
                    && !(asking.builds() && from.isZero()));
        }
    };

    private static final long SEED_FALSE_GIVES = 1L;

    @Override
    public Value randomise(RandomDraw draw) {
        return LogicValue.of((draw.next() & 1) == 1);
    }

    @Override
    public long asRandomSeed(ToLongFunction<byte[]> octetChecksum) {
        return truth ? System.nanoTime() : SEED_FALSE_GIVES;
    }

    @Override
    public Value calculate(Value right, ArithmeticOperation operation) {
        throw refusePartner(right);
    }

    public static Raised refusePartner(Value right) {
        return Raised.of(EvaluationFailure.EXPECT_VAL, TYPE, right.datatype());
    }


    @Override
    public Value combineBitwise(Value right, BitwiseOperation operation) {
        return LogicValue.of(operation.onLogics(truth, readTruthFrom(right)));
    }

    private boolean readTruthFrom(Value right) {
        if (right instanceof LogicValue(boolean theirs)) {
            return theirs;
        }
        throw refusePartner(right);
    }


    private static final LogicValue TRUE = new LogicValue(true);
    private static final LogicValue FALSE = new LogicValue(false);

    public static LogicValue of(boolean truth) {
        return truth ? TRUE : FALSE;
    }

    public static LogicValue yes() {
        return TRUE;
    }

    public static LogicValue answerNo() {
        return FALSE;
    }

    @Override
    public Optional<Value> asDecimal(AnyDecimalValue.AnyDecimalDatatype wanted, Conversion asking) {
        return asking.builds()
                ? Optional.of(
                        asItStands(wanted, truth() ? 1.0 : 0.0))
                : Optional.empty();
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    @Override
    public boolean isTruthy() {
        return truth;
    }

    @Override
    public String toString() {
        return Boolean.toString(truth);
    }
}
