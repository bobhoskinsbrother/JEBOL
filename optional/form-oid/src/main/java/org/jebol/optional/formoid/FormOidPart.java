package org.jebol.optional.formoid;

import org.jebol.domain.eval.OptionalNatives;
import org.jebol.domain.value.DefaultNative;

import java.util.List;

public final class FormOidPart implements OptionalNatives {

    @Override
    public String partName() {
        return "form-oid";
    }

    @Override
    public List<DefaultNative> make() {
        return List.of(new FormOidNative());
    }
}
