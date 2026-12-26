package dev.jebol.domain.eval;

import dev.jebol.domain.value.*;

import java.util.Optional;
import java.util.function.Predicate;

final class BlockPath {

    private BlockPath() {
    }

    static Value read(AnyBlockValue block, Value selector) {
        return findPositionIn(block, selector)
                .map(at -> block.storage().at(at))
                .orElseGet(NoneValue::none);
    }

    static Optional<Integer> findPositionIn(AnyBlockValue block, Value selector) {
        int at = switch (selector) {
            case IntegerValue(long counted) -> block.findPlaceCounted((int) counted);
            case AnyWordValue name -> findAfterFirstMatch(
                    block, item ->
                    item instanceof AnyWordValue held
                            && held.canonical().equals(name.canonical()));
            default -> findAfterFirstMatch(
                    block, item ->
                    Comparison.areLooselyEqual(item, selector));
        };
        return at >= 1 && at <= block.storageLength() ? Optional.of(at) : Optional.empty();
    }

    static boolean isNowhereAtAllSoWriteQuietlyDoesNothing(Value selector) {
        return selector instanceof IntegerValue(long counted) && counted == 0;
    }

    private static int findAfterFirstMatch(AnyBlockValue block, Predicate<Value> matches) {
        for (int at = block.index(); at <= block.storageLength(); at++) {
            if (matches.test(block.storage().at(at))) {
                return at + 1;
            }
        }
        return RebolSeries.NO_PLACE;
    }
}
