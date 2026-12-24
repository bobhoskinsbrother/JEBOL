package org.jebol.domain.value;

public final class ContextSlot implements Slot {

    private final Context context;
    private final String spelling;
    private final String canonical;

    private Value value = UnsetValue.unset();
    private boolean protectedFromAssignment;
    private boolean hidden;

    ContextSlot(Context context, String spelling, String canonical) {
        this.context = context;
        this.spelling = spelling;
        this.canonical = canonical;
    }

    public Context context() {
        return context;
    }

    public boolean isItsContextsOwnSelf() {
        return context.isItsOwnSelf(this);
    }

    /** As first written, case preserved. */
    public String spelling() {
        return spelling;
    }

    /** Lowercased, the form used for lookup. */
    public String canonical() {
        return canonical;
    }

    @Override
    public Value value() {
        return value;
    }

    @Override
    public void setValue(Value replacement) {
        requireValue(replacement);
        if (protectedFromAssignment) {
            throw new SlotIsProtected(spelling);
        }
        this.value = replacement;
    }

    public void setBeneathAnyProtection(Value replacement) {
        requireValue(replacement);
        this.value = replacement;
    }

    private static void requireValue(Value replacement) {
        if (replacement == null) {
            throw new IllegalArgumentException(
                    "a slot holds unset, never null: use UnsetValue.unset()");
        }
    }

    public boolean isProtected() {
        return protectedFromAssignment;
    }

    public void requireAssignable() {
        if (protectedFromAssignment) {
            throw Raised.of(EvaluationFailure.LOCKED_WORD, SetWordValue.of(spelling));
        }
    }

    public void protectFromAssignment(boolean refusing) {
        this.protectedFromAssignment = refusing;
    }

    /**
     * Whether this field is concealed from outside the object. Code written
     * inside the object still reaches it.
     */
    public boolean isHidden() {
        return hidden;
    }

    public void hide() {
        this.hidden = true;
    }

    public void copyGuards(ContextSlot original) {
        this.protectedFromAssignment = original.protectedFromAssignment;
        this.hidden = original.hidden;
    }

    public boolean holdsUnset() {
        return value instanceof UnsetValue;
    }

    @Override
    public String toString() {
        return spelling + ": " + value;
    }
}
