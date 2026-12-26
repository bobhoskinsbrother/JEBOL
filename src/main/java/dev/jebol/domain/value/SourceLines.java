package dev.jebol.domain.value;

import java.util.Arrays;

public final class SourceLines {

    public static final int NO_LINE = 0;

    private static final int FIRST_CAPACITY = 8;

    private final String file;
    private int[] lines = new int[FIRST_CAPACITY];
    private int length;

    public SourceLines(String file) {
        this.file = file;
    }

    public String file() {
        return file;
    }

    public void add(int line) {
        putAt(length + 1, line);
    }

    int lineAt(int oneBasedIndex) {
        return oneBasedIndex >= 1 && oneBasedIndex <= length ? lines[oneBasedIndex - 1] : NO_LINE;
    }

    void forgetAt(int oneBasedIndex) {
        if (oneBasedIndex <= length) {
            lines[oneBasedIndex - 1] = NO_LINE;
        }
    }

    void makeRoom(int oneBasedIndex, int count) {
        if (oneBasedIndex > length) {
            return;
        }
        ensureCapacity(length + count);
        System.arraycopy(lines, oneBasedIndex - 1, lines, oneBasedIndex - 1 + count, length - oneBasedIndex + 1);
        Arrays.fill(lines, oneBasedIndex - 1, oneBasedIndex - 1 + count, NO_LINE);
        length += count;
    }

    void remove(int oneBasedIndex, int count) {
        int next = Math.min(oneBasedIndex + count, length + 1);
        if (next <= oneBasedIndex) {
            return;
        }
        System.arraycopy(lines, next - 1, lines, oneBasedIndex - 1, length - next + 1);
        length -= next - oneBasedIndex;
    }

    void move(int fromIndex, int toIndex, int howMany) {
        int[] moving = new int[howMany];
        for (int at = 0; at < howMany; at++) {
            moving[at] = lineAt(fromIndex + at);
        }
        for (int at = 0; at < howMany; at++) {
            putAt(toIndex + at, moving[at]);
        }
    }

    SourceLines copyFrom(int oneBasedIndex) {
        SourceLines copy = new SourceLines(file);
        for (int at = oneBasedIndex; at <= length; at++) {
            copy.add(lines[at - 1]);
        }
        return copy;
    }

    private void putAt(int oneBasedIndex, int line) {
        if (oneBasedIndex > length) {
            ensureCapacity(oneBasedIndex);
            Arrays.fill(lines, length, oneBasedIndex, NO_LINE);
            length = oneBasedIndex;
        }
        lines[oneBasedIndex - 1] = line;
    }

    private void ensureCapacity(int required) {
        if (required > lines.length) {
            lines = Arrays.copyOf(lines, Math.max(required, lines.length * 2));
        }
    }
}
