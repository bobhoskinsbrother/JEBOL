package dev.jebol.domain.eval.natives;

import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class AcosNative extends OneNumberNative {

    @Override
    public String nativeName() {
        return "acos";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("value", Set.of(DecimalValue.TYPE)));
    }

    @Override
    protected double answerFor(double quantity) {
        return Math.acos(quantity);
    }
}
