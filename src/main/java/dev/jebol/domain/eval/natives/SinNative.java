package dev.jebol.domain.eval.natives;

import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class SinNative extends OneNumberNative {

    @Override
    public String nativeName() {
        return "sin";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("value", Set.of(DecimalValue.TYPE)));
    }

    @Override
    protected double answerFor(double quantity) {
        return Math.sin(quantity);
    }
}
