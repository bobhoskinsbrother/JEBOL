package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;

public class PowerAction extends ArithmeticNative implements ActionValue {

    @Override
    public String nativeName() {
        return "power";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsOnlyNumbers("base", "exponent");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value base = arguments.get(0);
            Value exponent = arguments.get(1);
            switch (base) {
                case IntegerValue ignored -> { }
                case AnyDecimalValue ignored -> { }
                case LogicValue ignored -> throw LogicValue.refusePartner(exponent);
                case TimeValue ignored -> throw Raised.notRelatedToAction(base, nativeName());
                case PairValue ignored -> throw Raised.notRelatedToAction(base, nativeName());
                case DateValue day when exponent instanceof IntegerValue number -> {
                    Int32.read(number);
                    refuseDatatype(day);
                }
                default -> refuseDatatype(base);
            }
            if (!Comparison.isNumeric(exponent)) {
                return refuseArgument(base, "number");
            }
            double raised = raise(Comparison.asDouble(base), Comparison.asDouble(exponent));
            return areBothPercents(base, exponent)
                    ? PercentValue.of(raised)
                    : DecimalValue.of(raised);
        };
    }

    private double raise(double base, double exponent) {
        return base == 0 && exponent != 0 ? base : Math.pow(base, exponent);
    }

    private boolean areBothPercents(Value base, Value exponent) {
        return base instanceof PercentValue && exponent instanceof PercentValue;
    }
}
