package dev.jebol.domain.eval.ports;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.value.Value;

public interface OptionalSchemeActor {

    String schemeName();

    Value make(GrantedServices granted);
}
