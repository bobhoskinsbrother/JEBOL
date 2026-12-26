package dev.jebol.optional.formoid;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.OptionalNatives;
import dev.jebol.domain.value.DefaultNative;

import java.util.List;

public final class FormOidPart implements OptionalNatives {

    @Override
    public String partName() {
        return "form-oid";
    }

    @Override
    public List<DefaultNative> make(GrantedServices granted) {
        return List.of(new FormOidNative());
    }
}
