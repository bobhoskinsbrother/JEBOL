package dev.jebol.domain.parse;

import dev.jebol.domain.value.EndValue;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.Value;

final class WalkReport {

    private static final String END_OF_RULES = "#(end)";
    private static final int LONGEST_RULE = 74;
    private static final int LONGEST_INPUT = 72;
    private static final char FIRST_PRINTABLE = ' ';

    private WalkReport() {
    }

    static String describe(Value nextRule, Value inputHere) {
        String rule = nextRule instanceof EndValue
                ? END_OF_RULES
                : Molder.moldWithin(nextRule, LONGEST_RULE, Molder::moldFlat);
        String input = Molder.moldWithin(inputHere, LONGEST_INPUT, Molder::moldFlat);
        return onOneLine(rule) + ": " + onOneLine(input);
    }

    private static String onOneLine(String molded) {
        StringBuilder printable = new StringBuilder(molded.length());
        molded.chars().forEach(each -> printable.append(each < FIRST_PRINTABLE ? FIRST_PRINTABLE : (char) each));
        return printable.toString();
    }
}
