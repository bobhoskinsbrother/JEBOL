package org.jebol.domain.eval;

import org.jebol.domain.value.Molder;
import org.jebol.domain.value.TupleValue;

public final class RebolVersion {

    public static final String PRODUCT = "core";
    public static final String TEXT = Molder.form(number());

    private RebolVersion() {
    }

    public static TupleValue number() {
        return TupleValue.of(3, 22, 5);
    }
}
