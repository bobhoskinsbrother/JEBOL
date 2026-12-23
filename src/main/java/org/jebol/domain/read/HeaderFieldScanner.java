package org.jebol.domain.read;

import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class HeaderFieldScanner {

    private static final char NUL = 0;
    private static final char DELETE = 0x7F;
    private static final char NO_BREAK_SPACE = 0xA0;
    private static final String SYMBOLS_IN_NAME = "!&*=?^`|~";
    private static final String MARKS_INSIDE_NAME = ".-_";

    private final String header;
    private final Map<String, List<String>> valuesByName = new LinkedHashMap<>();
    private int at;

    private HeaderFieldScanner(String header) {
        this.header = header;
    }

    public static List<Value> scan(String header) {
        HeaderFieldScanner scanner = new HeaderFieldScanner(header);
        scanner.scanFields();
        return scanner.namesAndValues();
    }

    private void scanFields() {
        while (hasMore() && (isBlank(current()) || isLineBreak(current()))) {
            at++;
        }
        while (scanField()) {
            skipLineBreak();
        }
    }

    private boolean scanField() {
        if (!hasMore() || !startsName(current())) {
            return false;
        }
        int start = at;
        while (hasMore() && continuesName(current())) {
            at++;
        }
        if (!hasMore() || current() != ':') {
            return false;
        }
        String name = header.substring(start, at);
        at++;
        valuesByName.computeIfAbsent(name, unseen -> new ArrayList<>()).add(scanValue());
        return true;
    }

    private String scanValue() {
        skipBlanks();
        StringBuilder value = new StringBuilder(restOfLine());
        while (isContinuedOnNextLine()) {
            skipLineBreak();
            skipBlanks();
            value.append(' ').append(restOfLine());
        }
        return value.toString();
    }

    private boolean isContinuedOnNextLine() {
        int here = at;
        skipLineBreak();
        boolean continued = at > here && hasMore() && current() != NUL && isBlank(current());
        at = here;
        return continued;
    }

    private String restOfLine() {
        int start = at;
        while (hasMore() && current() != NUL && !isLineBreak(current())) {
            at++;
        }
        return header.substring(start, at);
    }

    private void skipBlanks() {
        while (hasMore() && isBlank(current())) {
            at++;
        }
    }

    private void skipLineBreak() {
        if (hasMore() && current() == '\r') {
            at++;
        }
        if (hasMore() && current() == '\n') {
            at++;
        }
    }

    private List<Value> namesAndValues() {
        List<Value> fields = new ArrayList<>();
        valuesByName.forEach((name, values) -> {
            fields.add(SetWordValue.of(name));
            fields.add(values.size() == 1 ? StringValue.of(values.get(0)) : blockOf(values));
        });
        return fields;
    }

    private static Value blockOf(List<String> values) {
        List<Value> texts = new ArrayList<>();
        values.forEach(value -> texts.add(StringValue.of(value)));
        return BlockValue.of(texts);
    }

    private boolean hasMore() {
        return at < header.length();
    }

    private char current() {
        return header.charAt(at);
    }

    private static boolean startsName(char letter) {
        return letter >= 'a' && letter <= 'z' || letter >= 'A' && letter <= 'Z'
                || SYMBOLS_IN_NAME.indexOf(letter) >= 0
                || letter > DELETE && letter != NO_BREAK_SPACE;
    }

    private static boolean continuesName(char letter) {
        return startsName(letter) || letter >= '0' && letter <= '9' || MARKS_INSIDE_NAME.indexOf(letter) >= 0;
    }

    private static boolean isBlank(char letter) {
        return letter <= ' ' && !isLineBreak(letter) || letter == DELETE || letter == NO_BREAK_SPACE;
    }

    private static boolean isLineBreak(char letter) {
        return letter == '\r' || letter == '\n';
    }
}
