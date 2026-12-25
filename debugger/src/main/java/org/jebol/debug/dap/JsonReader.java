package org.jebol.debug.dap;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class JsonReader {

    private static final Object NULL = new Object();
    private static final int DEEPEST = 200;
    private static final int HEXADECIMAL = 16;
    private static final int DIGITS_OF_ESCAPE = 4;
    private static final String WHITE = " \t\r\n";
    private static final Pattern NUMBER = Pattern.compile("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][-+]?[0-9]+)?");
    private static final Map<String, Object> NAMED = Map.of("true", true, "false", false, "null", NULL);

    private final String json;
    private int at;
    private int depth;

    JsonReader(String json) {
        this.json = json;
    }

    Message readObject() {
        Object read = readValue();
        skipWhite();
        if (at < json.length() || !(read instanceof Message message)) {
            throw refuse("a single object");
        }
        return message;
    }

    private Object readValue() {
        skipWhite();
        return switch (peek()) {
            case '{' -> readNested(this::readFields);
            case '[' -> readNested(this::readItems);
            case '"' -> readText();
            default -> readNumberOrName();
        };
    }

    private interface Nested {

        Object read();
    }

    private Object readNested(Nested nested) {
        depth++;
        if (depth > DEEPEST) {
            throw refuse("less nesting");
        }
        at++;
        Object read = nested.read();
        depth--;
        return read;
    }

    private Message readFields() {
        Map<String, Object> fields = new LinkedHashMap<>();
        if (isNext('}')) {
            return Message.holding(fields);
        }
        do {
            skipWhite();
            if (peek() != '"') {
                throw refuse("a name");
            }
            String name = readText();
            require(':');
            Object value = readValue();
            if (value != NULL) {
                fields.put(name, value);
            }
        } while (isNext(','));
        require('}');
        return Message.holding(fields);
    }

    private List<Object> readItems() {
        List<Object> items = new ArrayList<>();
        if (isNext(']')) {
            return items;
        }
        do {
            Object value = readValue();
            if (value != NULL) {
                items.add(value);
            }
        } while (isNext(','));
        require(']');
        return items;
    }

    private String readText() {
        StringBuilder text = new StringBuilder();
        at++;
        while (peek() != '"') {
            char letter = json.charAt(at++);
            text.append(letter == '\\' ? readEscape() : letter);
        }
        at++;
        return text.toString();
    }

    private char readEscape() {
        char named = peek();
        at++;
        return switch (named) {
            case '"', '\\', '/' -> named;
            case 'n' -> '\n';
            case 't' -> '\t';
            case 'r' -> '\r';
            case 'b' -> '\b';
            case 'f' -> '\f';
            case 'u' -> readCodeUnit();
            default -> throw refuse("an escape");
        };
    }

    private char readCodeUnit() {
        int unit = 0;
        for (int digits = 0; digits < DIGITS_OF_ESCAPE; digits++) {
            int digit = Character.digit(peek(), HEXADECIMAL);
            if (digit < 0) {
                throw refuse("four hexadecimal digits");
            }
            unit = unit * HEXADECIMAL + digit;
            at++;
        }
        return (char) unit;
    }

    private Object readNumberOrName() {
        Matcher number = NUMBER.matcher(json).region(at, json.length());
        if (number.lookingAt()) {
            at = number.end();
            return asNumber(number.group());
        }
        for (Map.Entry<String, Object> named : NAMED.entrySet()) {
            if (json.startsWith(named.getKey(), at)) {
                at += named.getKey().length();
                return named.getValue();
            }
        }
        throw refuse("a value");
    }

    private static Object asNumber(String written) {
        try {
            long whole = Long.parseLong(written);
            boolean isShort = whole == (int) whole;
            return isShort ? (Object) Integer.valueOf((int) whole) : (Object) Long.valueOf(whole);
        } catch (NumberFormatException notWhole) {
            return Double.valueOf(written);
        }
    }

    private boolean isNext(char wanted) {
        skipWhite();
        boolean isThere = at < json.length() && json.charAt(at) == wanted;
        if (isThere) {
            at++;
        }
        return isThere;
    }

    private void require(char wanted) {
        if (!isNext(wanted)) {
            throw refuse("'" + wanted + "'");
        }
    }

    private void skipWhite() {
        while (at < json.length() && WHITE.indexOf(json.charAt(at)) >= 0) {
            at++;
        }
    }

    private char peek() {
        if (at >= json.length()) {
            throw refuse("more");
        }
        return json.charAt(at);
    }

    private IllegalArgumentException refuse(String wanted) {
        return new IllegalArgumentException("not JSON: expected " + wanted + " at character " + at);
    }
}
