package org.jebol.domain.value;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntPredicate;

public record Trimming(Set<String> asked, Optional<Value> given) {

    private static final IntPredicate LINE_FEED_SPACE_RETURN_OR_TAB = letter ->
            letter == '\n' || letter == ' ' || letter == '\r' || letter == '\t';

    public boolean fromHead() {
        return asked.contains("head") || !asked.contains("tail");
    }

    public boolean fromTail() {
        return asked.contains("tail") || !asked.contains("head");
    }

    public boolean isHeadRequested() {
        return asked.contains("head");
    }

    public boolean isTailRequested() {
        return asked.contains("tail");
    }

    public boolean everywhere() {
        return asked.contains("all");
    }

    public boolean ofGivenCharacters() {
        return asked.contains("with");
    }

    public boolean intoOneLine() {
        return asked.contains("lines");
    }

    public boolean ofCommonIndent() {
        return asked.contains("auto");
    }

    public void refuseContradictions() {
        boolean everyMatch = everywhere() || ofGivenCharacters();
        boolean byPlace = isHeadRequested() || isTailRequested() || intoOneLine() || ofCommonIndent();
        if (everyMatch && byPlace || ofCommonIndent() && (isHeadRequested() || intoOneLine())) {
            throw Raised.of(EvaluationFailure.BAD_REFINES);
        }
    }

    public void refuseWhatOnlyTextServes() {
        boolean atEnd = isHeadRequested() || isTailRequested();
        if (everywhere() && atEnd || ofGivenCharacters() || ofCommonIndent() || intoOneLine()) {
            throw Raised.of(EvaluationFailure.BAD_REFINES);
        }
    }

    public void refuseEveryRefinementOnFields() {
        if (!asked.isEmpty()) {
            throw Raised.of(EvaluationFailure.BAD_REFINES);
        }
    }

    IntPredicate unwantedLetters() {
        return switch (given.orElseGet(NoneValue::none)) {
            case NoneValue ignored -> LINE_FEED_SPACE_RETURN_OR_TAB;
            case CharacterValue character -> isAmong(character.codepoint());
            case IntegerValue whole -> isAmong(Int32.readAtLeast(0, whole));
            case AnyStringValue text -> isAmong(text.text().codePoints().toArray());
            case BinaryValue bytes ->
                    isAmong(new String(bytes.readBytesFromHere(), StandardCharsets.UTF_8).codePoints().toArray());
            default -> isAmong();
        };
    }

    private static IntPredicate isAmong(int... letters) {
        return letter -> {
            for (int unwanted : letters) {
                if (unwanted == letter) {
                    return true;
                }
            }
            return false;
        };
    }
}
