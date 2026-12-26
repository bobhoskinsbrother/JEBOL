package dev.jebol.domain.value;

import java.util.AbstractList;
import java.util.List;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.function.IntFunction;

final class SeriesView extends AbstractList<Value> implements RandomAccess {

    private final int size;
    private final IntFunction<Value> readAt;

    private SeriesView(int size, IntFunction<Value> readAt) {
        this.size = size;
        this.readAt = readAt;
    }

    static List<Value> of(int size, IntFunction<Value> readAt) {
        return new SeriesView(size, readAt);
    }

    @Override
    public Value get(int index) {
        return readAt.apply(Objects.checkIndex(index, size));
    }

    @Override
    public int size() {
        return size;
    }
}
