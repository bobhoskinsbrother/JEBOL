package dev.jebol.adapter.web;

import dev.jebol.adapter.host.DrawingJson;
import dev.jebol.domain.host.PasswordInput;

record TypingMessage(String fields) {

    static TypingMessage takeTyping(String heading) {
        return new TypingMessage(writeHeld(true, heading));
    }

    static TypingMessage takePassword(PasswordInput input) {
        return new TypingMessage(writeHeld(true, "Password") + "," + writeInput(input));
    }

    static TypingMessage movePassword(PasswordInput input) {
        return new TypingMessage(writeField("moved", true) + "," + writeInput(input));
    }

    static TypingMessage releaseTyping() {
        return new TypingMessage(writeHeld(false, ""));
    }

    String write() {
        return "{" + writeField("type", DrawingJson.asString("typing")) + "," + fields + "}";
    }

    private static String writeHeld(boolean held, String heading) {
        return writeField("held", held) + "," + writeField("heading", DrawingJson.asString(heading));
    }

    private static String writeInput(PasswordInput input) {
        return writeField("password", "{" + writeField("left", input.left())
                + "," + writeField("top", input.top())
                + "," + writeField("wide", input.wide())
                + "," + writeField("high", input.high())
                + "," + writeField("holdsText", input.holdsText()) + "}");
    }

    private static String writeField(String name, Object value) {
        return DrawingJson.asString(name) + ":" + value;
    }
}
