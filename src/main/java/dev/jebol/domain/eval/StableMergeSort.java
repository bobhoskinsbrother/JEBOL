package dev.jebol.domain.eval;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

final class StableMergeSort<T> {

    private static final int SHORTEST_RUN = 32;

    private final List<T> items;
    private final Comparator<T> order;
    private final List<Run> pending = new ArrayList<>();

    private StableMergeSort(List<T> items, Comparator<T> order) {
        this.items = items;
        this.order = order;
    }

    static <T> void sort(List<T> items, Comparator<T> order) {
        new StableMergeSort<>(items, order).sortAll();
    }

    private void sortAll() {
        if (items.size() <= SHORTEST_RUN) {
            insertFrom(0, 1, items.size());
            return;
        }
        int shortest = chooseShortestRun(items.size());
        int at = 0;
        while (at < items.size()) {
            int length = findRunAt(at);
            if (length < shortest) {
                int extended = Math.min(shortest, items.size() - at);
                insertFrom(at, length, extended);
                length = extended;
            }
            pending.add(new Run(at, length));
            mergeUnbalanced();
            at += length;
        }
        while (pending.size() > 1) {
            mergeAt(pending.size() - 2);
        }
    }

    private static int chooseShortestRun(int length) {
        int left = length;
        int remainder = 0;
        while (left >= SHORTEST_RUN) {
            remainder |= left & 1;
            left >>= 1;
        }
        return left + remainder;
    }

    private void insertFrom(int start, int sorted, int length) {
        for (int next = start + sorted; next < start + length; next++) {
            T inserted = items.get(next);
            int at = next;
            while (at > start && order.compare(items.get(at - 1), inserted) > 0) {
                items.set(at, items.get(at - 1));
                at--;
            }
            items.set(at, inserted);
        }
    }

    private int findRunAt(int start) {
        if (start + 1 >= items.size()) {
            return items.size() - start;
        }
        boolean descends = areOutOfOrderAt(start + 1);
        int end = start + 1;
        while (end < items.size() && areOutOfOrderAt(end) == descends) {
            end++;
        }
        if (descends) {
            Collections.reverse(items.subList(start, end));
        }
        return end - start;
    }

    private boolean areOutOfOrderAt(int second) {
        return order.compare(items.get(second - 1), items.get(second)) > 0;
    }

    private void mergeUnbalanced() {
        while (pending.size() > 1) {
            int top = pending.size() - 1;
            int last = pending.get(top).length();
            int middle = pending.get(top - 1).length();
            if (top >= 2 && pending.get(top - 2).length() <= middle + last) {
                mergeAt(pending.get(top - 2).length() < last ? top - 2 : top - 1);
            } else if (middle <= last) {
                mergeAt(top - 1);
            } else {
                return;
            }
        }
    }

    private void mergeAt(int first) {
        Run left = pending.get(first);
        Run right = pending.remove(first + 1);
        merge(left.start(), right.start(), right.start() + right.length());
        pending.set(first, new Run(left.start(), left.length() + right.length()));
    }

    private void merge(int start, int middle, int end) {
        List<T> left = new ArrayList<>(items.subList(start, middle));
        int fromLeft = 0;
        int fromRight = middle;
        int to = start;
        while (fromLeft < left.size() && fromRight < end) {
            boolean takesLeft = order.compare(left.get(fromLeft), items.get(fromRight)) <= 0;
            items.set(to++, takesLeft ? left.get(fromLeft++) : items.get(fromRight++));
        }
        while (fromLeft < left.size()) {
            items.set(to++, left.get(fromLeft++));
        }
    }

    private record Run(int start, int length) {
    }
}
