package org.jebol.debug;

import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.Construction;
import org.jebol.domain.value.Datatype;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.Value;

final class NothingIsMade implements Construction {

    @Override
    public Value make(Datatype datatype, Value specification) {
        return NoneValue.none();
    }

    @Override
    public Value makeFunction(AnyBlockValue spec, AnyBlockValue body) {
        return NoneValue.none();
    }
}
