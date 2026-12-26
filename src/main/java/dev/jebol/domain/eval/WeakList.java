package dev.jebol.domain.eval;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class WeakList<T> {

    private static final int FIRST_SIZE_TIDIED = 64;

    private final List<WeakReference<T>> entries = new ArrayList<>();
    private int sizeTidied = FIRST_SIZE_TIDIED;

    void add(T item) {
        if (entries.size() >= sizeTidied) {
            entries.removeIf(entry -> entry.get() == null);
            sizeTidied = Math.max(FIRST_SIZE_TIDIED, entries.size() * 2);
        }
        entries.add(new WeakReference<>(item));
    }

    void remove(T item) {
        for (int at = entries.size() - 1; at >= 0; at--) {
            if (entries.get(at).get() == item) {
                entries.remove(at);
                return;
            }
        }
    }

    Optional<T> takeNewest() {
        while (!entries.isEmpty()) {
            T newest = entries.remove(entries.size() - 1).get();
            if (newest != null) {
                return Optional.of(newest);
            }
        }
        return Optional.empty();
    }

    int size() {
        return entries.size();
    }
}
