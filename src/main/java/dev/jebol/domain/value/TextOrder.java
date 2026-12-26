package dev.jebol.domain.value;

public final class TextOrder {

    private TextOrder() {
    }

    public static int compare(String left, String right, boolean mindingCase) {
        int ours = 0;
        int theirs = 0;
        while (ours < left.length() && theirs < right.length()) {
            int one = left.codePointAt(ours);
            int other = right.codePointAt(theirs);
            int difference = compare(one, other, mindingCase);
            if (difference != 0) {
                return difference;
            }
            ours += Character.charCount(one);
            theirs += Character.charCount(other);
        }
        return (left.length() - ours) - (right.length() - theirs);
    }

    public static int compare(int one, int other, boolean mindingCase) {
        return mindingCase
                ? one - other
                : UnicodeCases.TABLES.toLower(one) - UnicodeCases.TABLES.toLower(other);
    }
}
