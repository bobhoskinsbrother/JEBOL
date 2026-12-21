package org.jebol.domain.value;

import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.stream.Collector;
import java.util.stream.Collectors;

public final class Lists {

    private Lists() {
    }

    public static <T> T first(List<T> values) {
        if (values.isEmpty()) {
            throw new NoSuchElementException();
        }
        return values.get(0);
    }

    public static <T> T last(List<T> values) {
        if (values.isEmpty()) {
            throw new NoSuchElementException();
        }
        return values.get(values.size() - 1);
    }

    public static <T> Collector<T, ?, List<T>> snapshot() {
        return Collectors.collectingAndThen(Collectors.toList(), Collections::unmodifiableList);
    }
}
