package org.jebol.domain.value;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

final class KeysAlikeApartFromCase {

    private record Folded(Datatype type, Object form) {
    }

    private final Map<Object, List<Value>> storedByFolding = new HashMap<>();

    KeysAlikeApartFromCase(Collection<Value> stored) {
        stored.forEach(this::add);
    }

    Value findFirstStoredLike(Value wanted) {
        List<Value> alike = storedByFolding.getOrDefault(fold(wanted), List.of());
        return alike.isEmpty() ? NoneValue.none() : Lists.first(alike);
    }

    void add(Value stored) {
        storedByFolding.merge(fold(stored), List.of(stored), this::join);
    }

    void remove(Value stored) {
        Object folding = fold(stored);
        List<Value> remaining = storedByFolding.getOrDefault(folding, List.of()).stream()
                .filter(alike -> !alike.equals(stored)).collect(Lists.snapshot());
        if (remaining.isEmpty()) {
            storedByFolding.remove(folding);
        } else {
            storedByFolding.put(folding, remaining);
        }
    }

    void clear() {
        storedByFolding.clear();
    }

    private List<Value> join(List<Value> earlier, List<Value> later) {
        return Stream.concat(earlier.stream(), later.stream()).collect(Lists.snapshot());
    }

    private Object fold(Value key) {
        return switch (key) {
            case AnyStringValue text -> new Folded(text.datatype(), foldText(text.text()));
            case AnyWordValue word -> new Folded(word.datatype(), word.canonical());
            case CharacterValue(int codepoint) -> new Folded(key.datatype(), Character.toLowerCase(codepoint));
            case AnyBlockValue block -> new Folded(block.datatype(), foldItems(block));
            default -> key;
        };
    }

    private List<Object> foldItems(AnyBlockValue block) {
        return block.remaining().stream().map(this::foldItem).collect(Lists.snapshot());
    }

    private Object foldItem(Value item) {
        return switch (item) {
            case AnyWordValue word -> new Folded(WordValue.TYPE, word.canonical());
            case IntegerValue(long number) -> new Folded(DecimalValue.TYPE, (double) number);
            case AnyDecimalValue number -> new Folded(DecimalValue.TYPE, number.quantity() + 0.0);
            default -> fold(item);
        };
    }

    private String foldText(String text) {
        StringBuilder folded = new StringBuilder(text.length());
        text.codePoints().forEach(codepoint ->
                folded.appendCodePoint(Character.toLowerCase(Character.toUpperCase(codepoint))));
        return folded.toString();
    }
}
