package org.jebol.domain.parse;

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
            if (!open.isEmpty()) {
                open.element().keep(List.of(BlockValue.of(kept)));
            } else if (result == null) {
                result = kept;
            } else {
                result.add(BlockValue.of(kept));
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
        open.push(new ForResult());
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
