package org.jebol.domain.parse;

import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.Value;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

final class Collecting {

    enum Destination { RESULT, NEW_BLOCK, INTO, AFTER }

    record Collection(Destination destination, AnyWordValue word, List<Value> kept) {

        static Collection forResult() {
            return new Collection(Destination.RESULT, null, new ArrayList<>());
        }

        static Collection forWord(Destination destination, AnyWordValue word) {
            return new Collection(destination, word, new ArrayList<>());
        }
    }

    private final Deque<Collection> open = new ArrayDeque<>();
    private List<Value> result;

    void start(Collection collection) {
        open.push(collection);
    }

    Collection stop() {
        return open.pop();
    }

    void keep(List<Value> values) {
        if (open.isEmpty()) {
            throw Raised.of(EvaluationFailure.PARSE_NO_COLLECT);
        }
        open.element().kept().addAll(values);
    }

    void refuseUnlessOpen() {
        if (open.isEmpty()) {
            throw Raised.of(EvaluationFailure.PARSE_NO_COLLECT);
        }
    }

    void addToResult(List<Value> kept) {
        if (!open.isEmpty()) {
            open.element().kept().add(BlockValue.of(kept));
        } else if (result == null) {
            result = kept;
        } else {
            result.add(BlockValue.of(kept));
        }
    }

    Optional<Value> result() {
        return Optional.ofNullable(result).map(BlockValue::of);
    }
}
