package dev.jebol.adapter.host;

import java.util.ArrayList;
import java.util.List;

public final class WindowsWords {

    private static final char QUOTE_MARK = '"';
    private static final char BACKSLASH = '\\';

    private WindowsWords() {
    }

    public static List<String> split(String line) {
        List<String> words = new ArrayList<>();
        int at = skipSpaces(line, 0);
        if (at >= line.length()) {
            return List.of(line);
        }
        at = readProgramName(line, at, words);
        while ((at = skipSpaces(line, at)) < line.length()) {
            at = readArgument(line, at, words);
        }
        return words;
    }

    static int readArgument(String line, int at, List<String> words) {
        StringBuilder word = new StringBuilder();
        boolean quoted = false;
        int position = at;
        while (position < line.length()) {
            char letter = line.charAt(position);
            if (letter == BACKSLASH) {
                int run = countBackslashes(line, position);
                position += run;
                boolean beforeQuote = isQuoteAt(line, position);
                word.append(String.valueOf(BACKSLASH).repeat(beforeQuote ? run / 2 : run));
                if (beforeQuote && run % 2 == 1) {
                    word.append(QUOTE_MARK);
                    position++;
                }
            } else if (letter == QUOTE_MARK && quoted && isQuoteAt(line, position + 1)) {
                word.append(QUOTE_MARK);
                position += 2;
            } else if (letter == QUOTE_MARK) {
                quoted = !quoted;
                position++;
            } else if (isSpace(letter) && !quoted) {
                break;
            } else {
                word.append(letter);
                position++;
            }
        }
        words.add(word.toString());
        return position;
    }

    private static int readProgramName(String line, int at, List<String> words) {
        if (isQuoteAt(line, at)) {
            int closing = line.indexOf(QUOTE_MARK, at + 1);
            int end = closing < 0 ? line.length() : closing;
            words.add(line.substring(at + 1, end));
            return closing < 0 ? end : end + 1;
        }
        int end = at;
        while (end < line.length() && !isSpace(line.charAt(end))) {
            end++;
        }
        words.add(line.substring(at, end));
        return end;
    }

    private static boolean isQuoteAt(String line, int at) {
        return at < line.length() && line.charAt(at) == QUOTE_MARK;
    }

    private static boolean isSpace(char letter) {
        return letter == ' ' || letter == '\t';
    }

    private static int countBackslashes(String line, int from) {
        int end = from;
        while (end < line.length() && line.charAt(end) == BACKSLASH) {
            end++;
        }
        return end - from;
    }

    private static int skipSpaces(String line, int from) {
        int at = from;
        while (at < line.length() && isSpace(line.charAt(at))) {
            at++;
        }
        return at;
    }
}
