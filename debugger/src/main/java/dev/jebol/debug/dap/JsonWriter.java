package dev.jebol.debug.dap;

import java.util.List;

final class JsonWriter {

    private static final int FIRST_PRINTABLE = 0x20;

    private final StringBuilder written = new StringBuilder();

    String write(Message message) {
        writeValue(message);
        return written.toString();
    }

    private void writeValue(Object value) {
        switch (value) {
            case Message message -> writeFields(message);
            case List<?> items -> writeItems(items);
            case String text -> writeText(text);
            case Integer number -> written.append(number);
            case Long number -> written.append(number);
            case Double number when Double.isFinite(number) -> written.append(number);
            case Boolean flag -> written.append(flag);
            default -> throw new IllegalArgumentException("no JSON for " + value.getClass());
        }
    }

    private void writeFields(Message message) {
        written.append('{');
        String before = "";
        for (var field : message.fields().entrySet()) {
            written.append(before);
            writeText(field.getKey());
            written.append(':');
            writeValue(field.getValue());
            before = ",";
        }
        written.append('}');
    }

    private void writeItems(List<?> items) {
        written.append('[');
        String before = "";
        for (Object item : items) {
            written.append(before);
            writeValue(item);
            before = ",";
        }
        written.append(']');
    }

    private void writeText(String text) {
        written.append('"');
        for (int at = 0; at < text.length(); at++) {
            char letter = text.charAt(at);
            if (letter == '"' || letter == '\\') {
                written.append('\\').append(letter);
            } else if (letter < FIRST_PRINTABLE || isHalfAlone(text, at)) {
                written.append(String.format("\\u%04x", (int) letter));
            } else {
                written.append(letter);
            }
        }
        written.append('"');
    }

    private static boolean isHalfAlone(String text, int at) {
        char letter = text.charAt(at);
        if (Character.isHighSurrogate(letter)) {
            return at + 1 == text.length() || !Character.isLowSurrogate(text.charAt(at + 1));
        }
        return Character.isLowSurrogate(letter) && (at == 0 || !Character.isHighSurrogate(text.charAt(at - 1)));
    }
}
