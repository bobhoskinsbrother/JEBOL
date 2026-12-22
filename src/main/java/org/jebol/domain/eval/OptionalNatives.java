package org.jebol.domain.eval;

import org.jebol.domain.value.DefaultNative;

import java.util.List;

public interface OptionalNatives {

    String partName();

    List<DefaultNative> make();

    default List<String> addToCatalogue(String catalogue) {
        return List.of();
    }
}
