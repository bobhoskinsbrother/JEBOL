package dev.jebol.devtools;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

final class Json {

    private static final char QUOTE = '"';
    private static final char BACKSLASH = '\\';

    private Json() {
    }

    static String escape(String text) {
        StringBuilder escaped = new StringBuilder();
        for (char each : text.toCharArray()) {
            if (each == QUOTE || each == BACKSLASH) {
                escaped.append(BACKSLASH).append(each);
            } else if (each < 0x20) {
                escaped.append(String.format("\\u%04x", (int) each));
            } else {
                escaped.append(each);
            }
        }
        return escaped.toString();
    }

    static String quoted(String text) {
        return QUOTE + escape(text) + QUOTE;
    }

    private static String list(List<String> texts) {
        return texts.stream().map(Json::quoted).collect(Collectors.joining(",", "[", "]"));
    }

    static String appJson(List<String> files, Optional<String> colour, String look, List<String> requires, String entry) {
        return "{" + quoted("files") + ":" + list(files)
                + colour.map(tuple -> "," + quoted("colour") + ":" + quoted(tuple)).orElse("")
                + "," + quoted("look") + ":" + quoted(look)
                + "," + quoted("requires") + ":" + list(requires)
                + "," + quoted("entry") + ":" + quoted(entry) + "}";
    }
}
