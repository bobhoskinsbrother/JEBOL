package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Arithmetic;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class ModNative extends ArithmeticNative {

    @Override
    public String nativeName() {
        return "mod";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAnythingDivisible("dividend", "divisor");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> Arithmetic.findRest(
                arguments.get(0), arguments.get(1),
                Arithmetic.Division.SIGN_FOLLOWS_DIVIDEND);
    }
}
