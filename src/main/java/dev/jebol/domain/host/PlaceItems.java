package dev.jebol.domain.host;

import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;

final class PlaceItems {

    List<Value> copyEach(List<Value> given) {
        return given.stream().map(this::copy).collect(Lists.snapshot());
    }

    Value copy(Value given) {
        return switch (given) {
            case BlockValue block -> BlockValue.of(copyEach(block.listItems()));
            case StringValue text -> StringValue.of(text.text());
            case WordValue word -> word;
            case IntegerValue whole -> whole;
            case DecimalValue decimal -> decimal;
            case LogicValue logic -> logic;
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, given);
        };
    }
}
