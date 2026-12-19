package org.jebol.extension.postgres;

import org.postgresql.core.Parser;

final class SqlParameters {

    private static final int MAXIMUM_DIGITS = 5;

    private SqlParameters() {
    }

    static int countIn(String sql, boolean standardStrings) {
        char[] text = sql.toCharArray();
        int highest = 0;
        for (int at = 0; at < text.length; at++) {
            switch (text[at]) {
                case '\'' -> at = Parser.parseSingleQuotes(text, at, standardStrings);
                case '"' -> at = Parser.parseDoubleQuotes(text, at);
                case '-' -> at = Parser.parseLineComment(text, at);
                case '/' -> at = Parser.parseBlockComment(text, at);
                case '$' -> {
                    int end = findDigitsEnd(text, at + 1);
                    if (end == at + 1) {
                        at = Parser.parseDollarQuotes(text, at);
                    } else if (at == 0 || !Parser.isIdentifierContChar(text[at - 1])) {
                        highest = Math.max(highest, readNumber(sql.substring(at + 1, end)));
                        at = end - 1;
                    }
                }
                default -> {
                }
            }
        }
        return highest;
    }

    private static int readNumber(String digits) {
        return digits.length() > MAXIMUM_DIGITS ? 0 : Integer.parseInt(digits);
    }

    private static int findDigitsEnd(char[] text, int from) {
        int end = from;
        while (end < text.length && text[end] >= '0' && text[end] <= '9') {
            end++;
        }
        return end;
    }
}
