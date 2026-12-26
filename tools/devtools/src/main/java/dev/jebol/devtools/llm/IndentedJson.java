package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class IndentedJson {

    private static final String STEP = "  ";
    private static final String HOLDER = "v";
    private static final int BEFORE_VALUE = Message.empty().with(HOLDER, true).write().indexOf("true");

    public String write(Message message) {
        return write(message, "") + "\n";
    }

    private String write(Object value, String indent) {
        return switch (value) {
            case Message message when !message.fields().isEmpty() ->
                    enclose("{", message.fields().entrySet(), field -> writeField(field, indent + STEP), "}", indent);
            case List<?> items when !items.isEmpty() ->
                    enclose("[", items, item -> write(item, indent + STEP), "]", indent);
            default -> writeAlone(value);
        };
    }

    private static <T> String enclose(String opening, Iterable<T> parts, Function<T, String> writing, String closing,
                                      String indent) {
        StringBuilder inside = new StringBuilder();
        for (T part : parts) {
            inside.append(inside.isEmpty() ? "" : ",").append('\n').append(indent).append(STEP)
                    .append(writing.apply(part));
        }
        return opening + inside + "\n" + indent + closing;
    }

    private String writeField(Map.Entry<String, Object> field, String indent) {
        return writeAlone(field.getKey()) + ": " + write(field.getValue(), indent);
    }

    private static String writeAlone(Object value) {
        String held = Message.empty().with(HOLDER, value).write();
        return held.substring(BEFORE_VALUE, held.length() - 1);
    }
}
