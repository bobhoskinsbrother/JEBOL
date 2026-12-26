package dev.jebol.debug.dap;

import dev.jebol.domain.value.Lists;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

public final class Message {

    private static final Message EMPTY = new Message(Map.of());

    private final Map<String, Object> fields;

    private Message(Map<String, Object> fields) {
        this.fields = fields;
    }

    public static Message empty() {
        return EMPTY;
    }

    static Message holding(Map<String, Object> fields) {
        return new Message(fields);
    }

    public static Message read(String json) {
        return new JsonReader(json).readObject();
    }

    public Message with(String name, Object value) {
        Map<String, Object> more = new LinkedHashMap<>(fields);
        more.put(name, value);
        return new Message(more);
    }

    public Message with(String name, Optional<?> value) {
        return value.map(given -> with(name, given)).orElse(this);
    }

    Message without(String name) {
        Map<String, Object> fewer = new LinkedHashMap<>(fields);
        fewer.remove(name);
        return new Message(fewer);
    }

    public Optional<String> text(String name) {
        return find(name, String.class);
    }

    public OptionalInt number(String name) {
        return find(name, Integer.class).map(OptionalInt::of).orElseGet(OptionalInt::empty);
    }

    public boolean isSet(String name) {
        return find(name, Boolean.class).orElse(false);
    }

    public Message part(String name) {
        return find(name, Message.class).orElse(EMPTY);
    }

    public List<Message> parts(String name) {
        return listEach(name, Message.class);
    }

    public List<String> texts(String name) {
        return listEach(name, String.class);
    }

    public Map<String, Object> fields() {
        return fields;
    }

    public String write() {
        return new JsonWriter().write(this);
    }

    private <T> Optional<T> find(String name, Class<T> kind) {
        return Optional.ofNullable(fields.get(name)).filter(kind::isInstance).map(kind::cast);
    }

    private <T> List<T> listEach(String name, Class<T> kind) {
        return find(name, List.class).stream()
                .flatMap(list -> ((List<?>) list).stream())
                .filter(kind::isInstance)
                .map(kind::cast)
                .collect(Lists.snapshot());
    }
}
