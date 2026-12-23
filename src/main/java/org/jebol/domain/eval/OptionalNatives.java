package org.jebol.domain.eval;

import org.jebol.domain.value.DefaultNative;

import java.util.List;

public interface OptionalNatives {

    String partName();

    List<DefaultNative> make(GrantedServices granted);

    default List<DefaultNative> makeCommands(GrantedServices granted) {
        return List.of();
    }

    default List<String> addToCatalogue(String catalogue) {
        return List.of();
    }
}
