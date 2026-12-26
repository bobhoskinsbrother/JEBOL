package dev.jebol.debug;

import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.Construction;
import dev.jebol.domain.value.Datatype;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Value;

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
