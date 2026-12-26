package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.value.Datatype;
import dev.jebol.domain.value.LitWordValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.WordValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.AnyWordValue;

import java.util.Set;

public abstract class EnvironmentNative extends HostNative {

    private static final char ZERO = 0;

    protected EnvironmentNative(GrantedServices granted) {
        super(granted);
    }

    protected Set<Datatype> acceptVariablesName() {
        return Set.of(StringValue.TYPE, WordValue.TYPE, LitWordValue.TYPE);
    }

    protected String readVariableNamedBy(Value asked) {
        return asked instanceof AnyWordValue word ? word.spelling() : ((AnyStringValue) asked).text();
    }

    protected Value endAtZeroCharacter(Value given) {
        return given instanceof AnyStringValue held && held.text().indexOf(ZERO) >= 0
                ? StringValue.of(held.text().substring(0, held.text().indexOf(ZERO)))
                : given;
    }
}
