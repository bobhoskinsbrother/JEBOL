package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.Comparison;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class RoundAction extends DefaultNative implements ActionValue {

    private static final int DIGITS_DECIMAL_KEEPS = 15;

    private static final double PERCENT_STEP = 0.01;

    @Override
    public String nativeName() {
        return "round";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("value"),
                Parameter.belongTo("to", "multiple", Set.of()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("to", "down", "even", "half-down", "floor", "ceiling", "half-ceiling");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value subject = arguments.get(0);
            Optional<Value> scale = refinementArgument("to", 0, arguments, refinements);
            if (subject instanceof TimeValue time) {
                return roundTime(time, scale, refinements);
            }
            scale.filter(TimeValue.class::isInstance).ifPresent(step -> {
                throw Raised.of(EvaluationFailure.INVALID_ARG, step);
            });
            if (subject instanceof PairValue(double x, double y)) {
                double step = scale.map(Comparison::asDouble).orElse(1.0);
                return PairValue.of(DecimalRounding.round(x, refinements, step),
                        DecimalRounding.round(y, refinements, step));
            }
            if (subject instanceof MoneyValue || scale.filter(MoneyValue.class::isInstance).isPresent()) {
                return roundAsMoneyRounds(subject, scale, refinements);
            }
            if (subject instanceof AnyDecimalValue) {
                return roundDecimal(subject, scale, refinements);
            }
            return roundInteger(((IntegerValue) subject).magnitude(), scale, refinements);
        };
    }

    private Value roundDecimal(Value subject, Optional<Value> scale, Set<String> refinements) {
        double value = Comparison.asDouble(subject);
        boolean isPercent = subject instanceof PercentValue;
        if (scale.isEmpty()) {
            double rounded = DecimalRounding.round(value, refinements, isPercent ? PERCENT_STEP : 1.0);
            return isPercent ? PercentValue.of(toFifteenDigits(rounded)) : DecimalValue.of(rounded);
        }
        double rounded = DecimalRounding.round(value, refinements, Comparison.asDouble(scale.get()));
        return switch (scale.get()) {
            case IntegerValue ignored -> IntegerValue.of((long) rounded);
            case PercentValue ignored -> PercentValue.of(toFifteenDigits(rounded));
            default -> isPercent ? PercentValue.of(toFifteenDigits(rounded)) : DecimalValue.of(rounded);
        };
    }

    private Value roundAsMoneyRounds(Value subject, Optional<Value> scale, Set<String> refinements) {
        Deci step = scale.map(this::readStepMoneyRoundsTo).orElse(Deci.ONE);
        Deci rounded = roundBy(MONEY.asDeci(subject), step, refinements);
        if (subject instanceof MoneyValue && scale.isPresent()) {
            return switch (scale.get()) {
                case PercentValue ignored -> PercentValue.of(rounded.toDouble());
                case DecimalValue ignored -> DecimalValue.of(rounded.toDouble());
                case IntegerValue ignored -> IntegerValue.of(rounded.toLong());
                default -> new MoneyValue(rounded);
            };
        }
        return new MoneyValue(rounded);
    }

    private Deci readStepMoneyRoundsTo(Value given) {
        if (!(given instanceof MoneyValue || given instanceof IntegerValue || given instanceof AnyDecimalValue)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, given);
        }
        Deci step = MONEY.asDeci(given);
        if (step.isZero()) {
            throw Raised.of(EvaluationFailure.ZERO_DIVIDE);
        }
        return step.absolute();
    }

    private Deci roundBy(Deci number, Deci step, Set<String> refinements) {
        if (refinements.contains("even")) {
            return number.roundHalfEvenTo(step);
        }
        if (refinements.contains("down")) {
            return number.truncateTo(step);
        }
        if (refinements.contains("half-down")) {
            return number.roundHalfTowardZeroTo(step);
        }
        if (refinements.contains("floor")) {
            return number.floorTo(step);
        }
        if (refinements.contains("ceiling")) {
            return number.ceilTo(step);
        }
        if (refinements.contains("half-ceiling")) {
            return number.roundHalfTowardCeilingTo(step);
        }
        return number.roundHalfAwayTo(step);
    }

    private static final MoneyCoercion MONEY = new MoneyCoercion();

    private Value roundInteger(long number, Optional<Value> scale, Set<String> refinements) {
        return scale.map(step -> switch (step) {
            case IntegerValue(long multiple) ->
                    IntegerValue.of(IntegerRounding.round(number, refinements, multiple));
            case PercentValue multiple ->
                    PercentValue.of(DecimalRounding.round(number, refinements, multiple.quantity()));
            case DecimalValue multiple ->
                    DecimalValue.of(DecimalRounding.round(number, refinements, multiple.quantity()));
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, step);
        }).orElseGet(() -> IntegerValue.of(number));
    }

    private Value roundTime(TimeValue time, Optional<Value> scale, Set<String> refinements) {
        long nanoseconds = time.nanoseconds();
        return scale.map(step -> switch (step) {
            case TimeValue(long multiple) ->
                    TimeValue.ofNanoseconds(IntegerRounding.round(nanoseconds, refinements, multiple));
            case DecimalValue multiple -> DecimalValue.of(DecimalRounding.round(nanoseconds, refinements,
                    multiple.quantity() * TimeValue.NANOSECONDS_PER_SECOND) / TimeValue.NANOSECONDS_PER_SECOND);
            case IntegerValue(long wholeSeconds) -> IntegerValue.of(roundToWholeSeconds(nanoseconds, wholeSeconds));
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, step);
        }).orElseGet(() -> TimeValue.ofNanoseconds(
                IntegerRounding.round(nanoseconds, refinements, TimeValue.NANOSECONDS_PER_SECOND)));
    }

    private static long roundToWholeSeconds(long nanoseconds, long wholeSeconds) {
        if (wholeSeconds < Integer.MIN_VALUE || wholeSeconds > Integer.MAX_VALUE) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, IntegerValue.of(wholeSeconds));
        }
        return IntegerRounding.round(nanoseconds, Set.of(), wholeSeconds * TimeValue.NANOSECONDS_PER_SECOND)
                / TimeValue.NANOSECONDS_PER_SECOND;
    }

    private double toFifteenDigits(double rounded) {
        return new BigDecimal(rounded).round(new MathContext(DIGITS_DECIMAL_KEEPS))
                .doubleValue();
    }
}
