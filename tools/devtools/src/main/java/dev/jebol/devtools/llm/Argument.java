package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;

import java.util.List;

record Argument(String name, Kind kind, String description, List<String> choices, boolean isNeeded) {

    enum Kind {
        TEXT("string", "text"),
        WHOLE_NUMBER("integer", "a whole number");

        private final String inSchema;
        private final String inWords;

        Kind(String inSchema, String inWords) {
            this.inSchema = inSchema;
            this.inWords = inWords;
        }
    }

    static Argument text(String name, String description) {
        return new Argument(name, Kind.TEXT, description, List.of(), true);
    }

    static Argument wholeNumber(String name, String description) {
        return new Argument(name, Kind.WHOLE_NUMBER, description, List.of(), true);
    }

    static Argument oneOf(String name, String description, String... choices) {
        return new Argument(name, Kind.TEXT, description, List.of(choices), true);
    }

    Argument orLeftOut() {
        return new Argument(name, kind, description, choices, false);
    }

    Message describe() {
        Message described = Message.empty().with("type", kind.inSchema).with("description", description);
        return choices.isEmpty() ? described : described.with("enum", choices);
    }

    void check(String tool, Message given) {
        Object value = given.fields().get(name);
        if (value == null) {
            if (isNeeded) {
                throw new ToolFailed(tool + " needs " + name + ": " + description);
            }
            return;
        }
        boolean isOfKind = kind == Kind.TEXT ? value instanceof String : value instanceof Integer;
        if (!isOfKind) {
            throw new ToolFailed(name + " is " + kind.inWords);
        }
        if (!choices.isEmpty() && !choices.contains(value)) {
            throw new ToolFailed(name + " is one of " + String.join(", ", choices));
        }
    }
}
