package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Arithmetic;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class ModuloNative extends ArithmeticNative {

    @Override
    public String nativeName() {
        return "modulo";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAnythingDivisible("dividend", "divisor");
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("floor");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> Arithmetic.isDivisible(arguments.get(0))
                ? Arithmetic.findRest(
                        arguments.get(0), arguments.get(1),
                        refinements.contains("floor")
                                ? Arithmetic.Division.SIGN_FOLLOWS_DIVISOR
                                : Arithmetic.Division.NEVER_NEGATIVE)
                : Arithmetic.answerUndividedLeftOperand(arguments.get(0), arguments.get(1));
    }
}
