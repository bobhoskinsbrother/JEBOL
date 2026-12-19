package org.jebol.extension.postgres;

import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;

record SchemeForm(String kind, List<Value> parts) {

    static SchemeForm read(AnyBlockValue written) {
        List<Value> parts = written.remaining();
        return new SchemeForm(((AnyWordValue) parts.getFirst()).spelling(), parts.subList(1, parts.size()));
    }

    static SchemeForm streamOf(SchemeForm query, int rows) {
        return new SchemeForm("stream", List.of(query.parts().getFirst(), IntegerValue.of(rows)));
    }

    String text(int at) {
        return ((AnyStringValue) parts.get(at)).text();
    }

    int count(int at) {
        return (int) ((IntegerValue) parts.get(at)).magnitude();
    }

    List<Optional<String>> values(int at) {
        return ((AnyBlockValue) parts.get(at)).remaining().stream()
                .map(value -> value instanceof AnyStringValue text ? Optional.of(text.text()) : Optional.<String>empty())
                .toList();
    }

    List<Integer> types(int at) {
        return ((AnyBlockValue) parts.get(at)).remaining().stream()
                .map(type -> (int) ((IntegerValue) type).magnitude()).toList();
    }
}
