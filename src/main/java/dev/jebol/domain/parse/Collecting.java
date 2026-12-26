package dev.jebol.domain.parse;

import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

final class Collecting {

    private interface Collection {

        void keep(List<Value> values);

        void close();
    }

    private final class ForResult implements Collection {

        private final List<Value> kept = new ArrayList<>();

        @Override
        public void keep(List<Value> values) {
            kept.addAll(values);
        }

        @Override
        public void close() {
            if (kept == result) {
                return;
            }
            if (open.isEmpty()) {
                result.add(BlockValue.of(kept));
            } else {
                open.element().keep(List.of(BlockValue.of(kept)));
            }
        }
    }

    private record ForWord(CollectTarget target) implements Collection {

        @Override
        public void keep(List<Value> values) {
            target.write(values);
        }

        @Override
        public void close() {
        }
    }

    private final Deque<Collection> open = new ArrayDeque<>();
    private List<Value> result;

    void startResult() {
        ForResult started = new ForResult();
        if (result == null && open.isEmpty()) {
            result = started.kept;
        }
        open.push(started);
    }

    void startWritingInto(CollectTarget target) {
        open.push(new ForWord(target));
    }

    void stop() {
        open.pop().close();
    }

    void keep(List<Value> values) {
        refuseUnlessOpen();
        open.element().keep(values);
    }

    void refuseUnlessOpen() {
        if (open.isEmpty()) {
            throw Raised.of(EvaluationFailure.PARSE_NO_COLLECT);
        }
    }

    Optional<Value> result() {
        return Optional.ofNullable(result).map(BlockValue::of);
    }
}
