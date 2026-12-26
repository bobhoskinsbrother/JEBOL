package dev.jebol.domain.eval;

import dev.jebol.domain.value.BinaryStorage;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.CharacterValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Int32;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.LenientUtf8;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.Value;

final class WritingIntoText {

    private static final int GREATEST_CODEPOINT = 0x10FFFF;

    private static final int GREATEST_OCTET = 0xFF;

    private static final int GREATEST_ASCII = 0x7F;

    private static final int WRITES_NOWHERE = 0;

    private final RebolSeries text;

    WritingIntoText(RebolSeries text) {
        this.text = text;
    }

    void write(int counted, Value written) {
        if (counted == WRITES_NOWHERE) {
            return;
        }
        int oneBased = text.findPlaceCounted(counted);
        if (oneBased == RebolSeries.NO_PLACE) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE);
        }
        int replacement = codepointFrom(written);
        text.requireChangeable();
        switch (text) {
            case BinaryValue octets when written instanceof IntegerValue || replacement <= GREATEST_ASCII ->
                    octets.storage().set(oneBased, replacement);
            case BinaryValue octets -> replaceCharacter(octets.storage(), oneBased, replacement);
            case AnyStringValue characters -> characters.storage().set(oneBased, replacement);
            default -> throw Raised.of(EvaluationFailure.BAD_PATH_SET);
        }
    }

    private static void replaceCharacter(BinaryStorage octets, int oneBased, int codepoint) {
        int replaced = LenientUtf8.lengthPromisedBy(octets.at(oneBased));
        octets.removeFrom(oneBased, replaced);
        octets.insertAllAt(oneBased, SeriesContents.collectOctetsContributedBy(CharacterValue.of(codepoint)));
    }

    private int codepointFrom(Value written) {
        return switch (written) {
            case CharacterValue(int codepoint) when codepoint > GREATEST_CODEPOINT ->
                    throw Raised.of(EvaluationFailure.BAD_PATH_SET);
            case CharacterValue(int codepoint) -> codepoint;
            case IntegerValue whole -> codepointCountedBy(whole);
            case RebolSeries other when other instanceof AnyStringValue || other instanceof BinaryValue ->
                    firstCodepoint(other);
            default -> throw Raised.of(EvaluationFailure.INVALID_PATH);
        };
    }

    private int codepointCountedBy(IntegerValue whole) {
        int counted = Int32.read(whole);
        if (counted < 0 || counted > GREATEST_CODEPOINT) {
            throw Raised.of(EvaluationFailure.BAD_PATH_SET);
        }
        if (text instanceof BinaryValue && counted > GREATEST_OCTET) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, whole);
        }
        return counted;
    }

    private int firstCodepoint(RebolSeries source) {
        if (source.atTail()) {
            throw Raised.of(EvaluationFailure.BAD_PATH_SET);
        }
        return switch (source) {
            case BinaryValue octets -> octets.storage().at(octets.index());
            case AnyStringValue characters -> characters.storage().at(characters.index());
            default -> throw Raised.of(EvaluationFailure.BAD_PATH_SET);
        };
    }
}
