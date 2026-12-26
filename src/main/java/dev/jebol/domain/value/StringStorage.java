package dev.jebol.domain.value;

/**
 * The mutable buffer behind every {@code any-string!} value.
 *
 * <p>Identity matters and equality does not, for the same reason as
 * {@link BlockStorage}: two buffers holding the same text are still two
 * buffers.
 */
public final class StringStorage extends SourceStorage {

    private final CodepointBuffer buffer;

    public StringStorage() {
        this.buffer = new CodepointBuffer();
    }

    public StringStorage(String text) {
        this.buffer = new CodepointBuffer(text);
    }

    /**
     * Empty, with room already taken for a given number of characters.
     *
     * <p>What {@code make string! 5000000} asks for. The size is a hint about
     * what is coming rather than a length -- the string is still empty -- but
     * it is not decoration: Rebol's own test makes a string that way and then
     * asks STATS whether the memory arrived.
     */
    public static StringStorage withRoomFor(int characters) {
        return new StringStorage(new CodepointBuffer(characters));
    }

    private StringStorage(CodepointBuffer reserved) {
        this.buffer = reserved;
    }

    public static StringStorage of(String text) {
        return new StringStorage(text);
    }

    @Override
    public int length() {
        return buffer.length();
    }

    /** The codepoint at a 1-based position. */
    @Override
    public int at(int oneBasedIndex) {
        return buffer.at(oneBasedIndex - 1);
    }

    public void set(int oneBasedIndex, int codepoint) {
        admitChange();
        buffer.set(oneBasedIndex - 1, codepoint);
    }

    public void append(int codepoint) {
        admitChange();
        buffer.append(codepoint);
    }

    public void insertAt(int oneBasedIndex, int codepoint) {
        admitChange();
        buffer.insertAt(oneBasedIndex - 1, codepoint);
    }

    public void replaceFrom(int oneBasedIndex, int[] replacement) {
        admitChange();
        buffer.replaceFrom(oneBasedIndex - 1, replacement);
    }

    public int removeAt(int oneBasedIndex) {
        admitChange();
        return buffer.removeAt(oneBasedIndex - 1);
    }

    public void insertAllAt(int oneBasedIndex, int[] added) {
        if (added.length > 0) {
            admitChange();
            buffer.insertAllAt(oneBasedIndex - 1, added);
        }
    }

    public void removeFrom(int oneBasedIndex, int howMany) {
        int removed = Math.min(howMany, length() - oneBasedIndex + 1);
        if (removed > 0) {
            admitChange();
            buffer.removeBetween(oneBasedIndex - 1, oneBasedIndex - 1 + removed);
        }
    }

    public void moveItems(int fromIndex, int toIndex, int howMany) {
        admitChange();
        buffer.moveCodepoints(fromIndex - 1, toIndex - 1, howMany);
    }

    /** The text from a 1-based position to the end. */
    public String textFrom(int oneBasedIndex) {
        return buffer.text(oneBasedIndex - 1, buffer.length());
    }

    public String text() {
        return buffer.text(0, buffer.length());
    }

    @Override
    public String toString() {
        return "StringStorage(" + buffer.length() + " codepoints)";
    }
}
