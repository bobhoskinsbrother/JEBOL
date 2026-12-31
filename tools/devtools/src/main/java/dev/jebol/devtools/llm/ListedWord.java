package dev.jebol.devtools.llm;

import java.util.List;
import java.util.stream.Collectors;

record ListedWord(String name, String value) {

    private static final int MOST_VALUES = 40;
    private static final int LONGEST_VALUE = 120;

    static String describe(List<ListedWord> words) {
        String listed = words.stream().limit(MOST_VALUES)
                .map(word -> "  " + word.name + " = " + cutShort(word.value)).collect(Collectors.joining("\n"));
        if (words.size() <= MOST_VALUES) {
            return listed;
        }
        return listed + "\n  and " + (words.size() - MOST_VALUES) + " more, whose values look shows when given one as value: "
                + words.stream().skip(MOST_VALUES).map(ListedWord::name).collect(Collectors.joining(", "));
    }

    private static String cutShort(String value) {
        return value.length() > LONGEST_VALUE ? value.substring(0, LONGEST_VALUE) + "..." : value;
    }
}
