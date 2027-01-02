package dev.jebol.domain.value;

import java.util.*;

/**
 * The mutable buffer behind every {@code block!}, {@code paren!} and path.
 *
 * <p>Identity matters here and equality does not: two storages holding the
 * same values are still two storages, and only the values pointing at one of
 * them see its mutations. So this deliberately does not override
 * {@code equals}.
 */
public final class BlockStorage extends ProtectableStorage {

    private static final Value[] EMPTY = new Value[0];
    private Value[] items;
    private int size;

    private final Set<Integer> lineBreaks = new HashSet<>();

    private SourceLines sourceLines;

    private boolean isLoadedByRunningCode;

    public BlockStorage() {
        items = EMPTY;
    }

    /**
     * A block of values, and never a block with a hole in it.
     *
     * <p>Refused at the door rather than tolerated further in. A null here is
     * absence smuggled in as a value, and it does not announce itself: it
     * survives every walk that only looks at what a value is, and surfaces
     * somewhere else entirely as a NullPointerException from a copy. One got
     * into a block read out of struct-test.r3 and came back out of
     * {@code remaining()} in the test harness, a whole file away from
     * whatever put it there.
     */
    public BlockStorage(Collection<? extends Value> initialItems) {
        items = initialItems.toArray(Value[]::new);
        size = items.length;
        for (int at = 0; at < size; at++) {
            if (items[at] == null) {
                throw new IllegalArgumentException(
                        "a block cannot hold null: position " + (at + 1) + " of "
                                + initialItems.size() + " is absent rather than a value, "
                                + "and unset! is how REBOL says that");
            }
            markIfCellIsMarked(at + 1);
        }
    }

    private void markIfCellIsMarked(int oneBasedIndex) {
        if (LineMarks.isMarked(items[oneBasedIndex - 1])) {
            lineBreaks.add(oneBasedIndex);
        }
    }

    private void takeMarkOfCell(int oneBasedIndex) {
        if (LineMarks.isMarked(items[oneBasedIndex - 1])) {
            lineBreaks.add(oneBasedIndex);
        } else {
            lineBreaks.remove(oneBasedIndex);
        }
    }

    public static BlockStorage of(Value... initialItems) {
        return new BlockStorage(List.of(initialItems));
    }

    public int length() {
        return size;
    }

    /** The value at a 1-based position. */
    public Value at(int oneBasedIndex) {
        return items[Objects.checkIndex(oneBasedIndex - 1, size)];
    }

    public void set(int oneBasedIndex, Value value) {
        admitChange();
        items[Objects.checkIndex(oneBasedIndex - 1, size)] = value;
        takeMarkOfCell(oneBasedIndex);
        if (sourceLines != null) {
            sourceLines.forgetAt(oneBasedIndex);
        }
    }

    public void keepSourceLines(SourceLines lines) {
        this.sourceLines = lines;
    }

    public boolean knowsItsSource() {
        return sourceLines != null;
    }

    public void markLoadedByRunningCode() {
        isLoadedByRunningCode = true;
    }

    public boolean isWrittenInScript() {
        return isLoadedByRunningCode || knowsItsSource();
    }

    public Optional<String> sourceFile() {
        return sourceLines == null ? Optional.empty() : Optional.of(sourceLines.file());
    }

    public int lineAt(int oneBasedIndex) {
        return sourceLines == null ? SourceLines.NO_LINE : sourceLines.lineAt(oneBasedIndex);
    }

    public void replaceKeepingMark(int oneBasedIndex, Value value) {
        admitChange();
        items[Objects.checkIndex(oneBasedIndex - 1, size)] = LineMarks.withMark(value, breaksLineAt(oneBasedIndex));
    }

    /**
     * Puts a word back where an equal word stands, binding aside.
     *
     * <p>For UNBIND, which reaches past protection because a word's binding
     * is not part of the series holding it. The C writes the binding fields
     * of the value in place -- {@code UNBIND(val)} inside
     * {@code Unbind_Block} -- so no series is being changed and a protected
     * block unbinds as any other does.
     */
    public void rebindAt(int oneBasedIndex, AnyWordValue word) {
        items[Objects.checkIndex(oneBasedIndex - 1, size)] = LineMarks.withMark(word, breaksLineAt(oneBasedIndex));
    }

    public void append(Value value) {
        admitChange();
        appendBeneathAnyProtection(value);
    }

    /** Appends as the runtime's own C does, which never asks whether a script protected the block. */
    public void appendBeneathAnyProtection(Value value) {
        ensureCapacity(size + 1);
        items[size++] = value;
        markIfCellIsMarked(size);
    }

    private void ensureCapacity(int required) {
        if (required > items.length) {
            int capacity = Math.max(4, items.length + items.length / 2);
            items = Arrays.copyOf(items, Math.max(required, capacity));
        }
    }

    private void makeRoom(int oneBasedIndex, int count) {
        int at = Objects.checkIndex(oneBasedIndex - 1, size + 1);
        ensureCapacity(size + count);
        System.arraycopy(items, at, items, at + count, size - at);
        size += count;
        moveLineBreaksFrom(oneBasedIndex, count);
        if (sourceLines != null) {
            sourceLines.makeRoom(oneBasedIndex, count);
        }
    }

    public void insertAt(int oneBasedIndex, Value value) {
        admitChange();
        makeRoom(oneBasedIndex, 1);
        items[oneBasedIndex - 1] = value;
        markIfCellIsMarked(oneBasedIndex);
    }

    public Value removeAt(int oneBasedIndex) {
        admitChange();
        Value removed = at(oneBasedIndex);
        System.arraycopy(items, oneBasedIndex, items, oneBasedIndex - 1, size - oneBasedIndex);
        items[--size] = null;
        lineBreaks.remove(oneBasedIndex);
        moveLineBreaksFrom(oneBasedIndex + 1, -1);
        if (sourceLines != null) {
            sourceLines.remove(oneBasedIndex, 1);
        }
        return removed;
    }

    public void removeFrom(int oneBasedIndex, int howMany) {
        int removed = Math.min(howMany, size - oneBasedIndex + 1);
        if (removed <= 0) {
            return;
        }
        admitChange();
        int next = oneBasedIndex + removed;
        System.arraycopy(items, next - 1, items, oneBasedIndex - 1, size - next + 1);
        Arrays.fill(items, size - removed, size, null);
        size -= removed;
        lineBreaks.removeIf(marked -> marked >= oneBasedIndex && marked < next);
        moveLineBreaksFrom(next, -removed);
        if (sourceLines != null) {
            sourceLines.remove(oneBasedIndex, removed);
        }
    }

    public void moveItems(int fromIndex, int toIndex, int howMany) {
        admitChange();
        System.arraycopy(items, fromIndex - 1, items, toIndex - 1, howMany);
        for (int at = 0; at < howMany; at++) {
            if (lineBreaks.contains(fromIndex + at)) {
                lineBreaks.add(toIndex + at);
            } else {
                lineBreaks.remove(toIndex + at);
            }
        }
        if (sourceLines != null) {
            sourceLines.move(fromIndex, toIndex, howMany);
        }
    }

    private void moveLineBreaksFrom(int oneBasedIndex, int distance) {
        if (lineBreaks.isEmpty()) {
            return;
        }
        List<Integer> moving = lineBreaks.stream()
                .filter(marked -> marked >= oneBasedIndex).collect(Lists.snapshot());
        moving.forEach(lineBreaks::remove);
        moving.forEach(marked -> lineBreaks.add(marked + distance));
    }

    /** Whether the position carries a line break. */
    public boolean breaksLineAt(int oneBasedIndex) {
        return lineBreaks.contains(oneBasedIndex);
    }

    /**
     * The line-start flags of another storage, counted from a position in it.
     *
     * <p>A marked position holds a marked value, so values carried across
     * carry their marks; this also carries the mark on the tail, which no
     * value holds. Binding is where that first mattered: it copies the block,
     * and a bound block molded on one line however its author had laid it
     * out, which is every block a script runs.
     */
    public void takeLineBreaksFrom(BlockStorage older, int startingAt) {
        for (int marked : older.lineBreaks) {
            if (marked >= startingAt && marked <= older.length() + 1) {
                setLineBreakAt(marked - startingAt + 1, true);
            }
        }
        isLoadedByRunningCode = older.isLoadedByRunningCode;
        if (older.sourceLines != null) {
            sourceLines = older.sourceLines.copyFrom(startingAt);
        }
    }

    /**
     * Puts a run of values in at a position, carrying their marks and moving
     * the marks already past that position out of their way.
     *
     * <p>A mark belongs to the value it precedes, so a run spliced into the
     * middle of a block takes its marks with it and pushes the rest along.
     * Inserting one value at a time leaves the flags where they were and
     * silently re-marks whichever values happen to land on those positions.
     *
     * <p>{@code marksFrom} may be null for a run that has no marks of its own,
     * which is what a computed list of values is.
     */
    public void spliceInAt(int oneBasedIndex, List<Value> incoming,
            BlockStorage marksFrom, int marksFromIndex) {

        admitChange();
        makeRoom(oneBasedIndex, incoming.size());
        for (int offset = 0; offset < incoming.size(); offset++) {
            items[oneBasedIndex - 1 + offset] = incoming.get(offset);
            int source = marksFromIndex + offset;
            if (marksFrom == this && source >= oneBasedIndex) {
                source += incoming.size();
            }
            if (marksFrom != null && marksFrom.breaksLineAt(source)) {
                lineBreaks.add(oneBasedIndex + offset);
            } else {
                markIfCellIsMarked(oneBasedIndex + offset);
            }
        }
    }

    /** The marks, read out so a caller that reorders the items can put them back. */
    public List<Boolean> lineBreaksFromHead() {
        List<Boolean> marks = new ArrayList<>(size);
        for (int at = 1; at <= size; at++) {
            marks.add(breaksLineAt(at));
        }
        return marks;
    }

    /** The marks, written back after the items were reordered. */
    public void setLineBreaksFromHead(List<Boolean> marks) {
        for (int at = 1; at <= marks.size(); at++) {
            setLineBreakAt(at, marks.get(at - 1));
        }
    }

    public void markFreshlyReadAt(int oneBasedIndex) {
        if (oneBasedIndex >= 1 && oneBasedIndex <= size
                && items[oneBasedIndex - 1] instanceof CopiesItsCell fresh) {
            fresh.markInPlace();
            lineBreaks.add(oneBasedIndex);
            return;
        }
        setLineBreakAt(oneBasedIndex, true);
    }

    public void setLineBreakAt(int oneBasedIndex, boolean breaks) {
        if (breaks) {
            lineBreaks.add(oneBasedIndex);
        } else {
            lineBreaks.remove(oneBasedIndex);
        }
        if (oneBasedIndex >= 1 && oneBasedIndex <= size) {
            items[oneBasedIndex - 1] = LineMarks.withMark(items[oneBasedIndex - 1], breaks);
        }
    }

    void clearLineBreaksBeforeItems() {
        for (int at = 1; at <= size; at++) {
            setLineBreakAt(at, false);
        }
    }

    /** A snapshot. Mutating the result does not touch this storage. */
    public List<Value> snapshot() {
        return List.of(size == items.length ? items : Arrays.copyOf(items, size));
    }

    @Override
    public String toString() {
        return "BlockStorage(" + size + " items)";
    }
}
