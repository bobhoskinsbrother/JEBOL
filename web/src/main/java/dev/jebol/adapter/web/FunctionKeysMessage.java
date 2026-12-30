package dev.jebol.adapter.web;

import dev.jebol.adapter.host.DrawingJson;

import java.util.List;
import java.util.stream.Collectors;

record FunctionKeysMessage(List<String> keys) {

    String write() {
        return "{\"type\":\"function-keys\",\"keys\":"
                + keys.stream().map(DrawingJson::asString).collect(Collectors.joining(",", "[", "]"))
                + "}";
    }
}
