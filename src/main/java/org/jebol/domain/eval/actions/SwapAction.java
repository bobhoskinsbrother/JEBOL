package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;

public class SwapAction extends DefaultNative implements ActionValue {

    @Override
    public String nativeName() {
        return "swap";
    }

    @Override
    public boolean refusesProtectedTarget() {
        return true;
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWhateverComesAlong("series", "with");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value here = arguments.get(0);
            Value there = arguments.get(1);
            return switch (here) {
                case GobValue gob -> refuseDatatype(gob);
                case ImageValue picture -> refuseDatatype(picture);
                case VectorValue vector -> refuseDatatype(vector);
                case AnyStringValue text when there instanceof AnyStringValue other
                        && text.datatype() == other.datatype() ->
                        text.swapFirstItemWith(other);
                case BinaryValue bytes when there instanceof BinaryValue other ->
                        bytes.swapFirstItemWith(other);
                case AnyBlockValue block when there instanceof AnyBlockValue other ->
                        block.swapFirstItemWith(other);
                case AnyStringValue ignored -> throw Raised.of(EvaluationFailure.NOT_SAME_TYPE);
                case BinaryValue ignored -> throw Raised.of(EvaluationFailure.NOT_SAME_TYPE);
                case AnyBlockValue ignored -> throw Raised.of(EvaluationFailure.INVALID_ARG, there);
                case Value anythingElse -> refuseArgument(anythingElse, "series1");
            };
        };
    }
}
