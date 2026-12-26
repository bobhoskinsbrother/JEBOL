package dev.jebol.domain.eval.bincode;

import dev.jebol.domain.value.GetPathValue;
import dev.jebol.domain.value.GetWordValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.function.UnaryOperator;

public record BincodeDialect(List<Value> items, UnaryOperator<Value> evaluate) {

    int size() {
        return items.size();
    }

    Value asWritten(int step) {
        return items.get(step);
    }

    Value withGetWordFetched(int step) {
        Value item = items.get(step);
        return item instanceof GetWordValue ? evaluate.apply(item) : item;
    }

    Value withGetWordOrPathFetched(int step) {
        Value item = items.get(step);
        return item instanceof GetPathValue ? evaluate.apply(item) : withGetWordFetched(step);
    }
}
