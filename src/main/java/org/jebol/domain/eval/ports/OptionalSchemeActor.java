package org.jebol.domain.eval.ports;

import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.value.Value;

public interface OptionalSchemeActor {

    String schemeName();

    Value make(GrantedServices granted);
}
