package dev.jebol.domain.render;

import dev.jebol.domain.value.AnyDecimalValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.PairValue;
import dev.jebol.domain.value.TupleValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.AnyWordValue;

import java.util.List;
import java.util.Optional;

final class DrawArguments {

    List<PairValue> collectEveryPairIn(List<Value> arguments) {
        return arguments.stream()
                .filter(PairValue.class::isInstance)
                .map(PairValue.class::cast).collect(Lists.snapshot());
    }

    Optional<Colour> readColourAt(List<Value> arguments, int slot) {
        return slot < arguments.size() && arguments.get(slot) instanceof TupleValue parts
                ? Optional.of(Colour.ofTuple(parts))
                : Optional.empty();
    }

    Optional<Colour> findColourIn(List<Value> arguments) {
        return readColourAt(arguments, 0);
    }

    Optional<PairValue> readPairAt(List<Value> arguments, int slot) {
        return slot < arguments.size() && arguments.get(slot) instanceof PairValue pair
                ? Optional.of(pair)
                : Optional.empty();
    }

    Optional<Double> readNumberAt(List<Value> arguments, int slot) {
        if (slot >= arguments.size()) {
            return Optional.empty();
        }
        return switch (arguments.get(slot)) {
            case AnyDecimalValue fraction -> Optional.of(fraction.quantity());
            case IntegerValue whole -> Optional.of((double) whole.magnitude());
            default -> Optional.empty();
        };
    }

    Optional<String> readWordAt(List<Value> arguments, int slot) {
        return slot < arguments.size() && arguments.get(slot) instanceof AnyWordValue word
                ? Optional.of(word.canonical())
                : Optional.empty();
    }

    List<Double> collectEveryNumberIn(List<Value> arguments) {
        return arguments.stream()
                .filter(one -> one instanceof AnyDecimalValue || one instanceof IntegerValue)
                .map(this::asNumber).collect(Lists.snapshot());
    }

    double asNumber(Value value) {
        return switch (value) {
            case AnyDecimalValue fraction -> fraction.quantity();
            case IntegerValue whole -> whole.magnitude();
            default -> 0;
        };
    }
}
