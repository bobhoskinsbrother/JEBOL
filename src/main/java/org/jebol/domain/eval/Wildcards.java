package org.jebol.domain.eval;

import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.UnicodeCases;
import org.jebol.domain.value.Value;

import java.util.Optional;

public record Wildcards(int anyRun, int oneCharacter) {

    public static final Wildcards STARS_AND_QUESTION_MARKS = new Wildcards('*', '?');

    private static final int NOWHERE = -1;

    public Wildcards overrideWith(Optional<Value> given) {
        return given.filter(AnyStringValue.class::isInstance)
                .map(chosen -> chooseFrom(((AnyStringValue) chosen).text().codePoints().toArray()))
                .orElse(this);
    }

    public boolean matchesWhole(String within, String pattern, boolean mindingCase) {
        int[] characters = within.codePoints().toArray();
        return findPatternEnd(characters, 0, characters.length,
                pattern.codePoints().toArray(), mindingCase) == characters.length;
    }

    public int findPatternEnd(int[] within, int from, int upTo, int[] pattern, boolean mindingCase) {
        int at = from;
        int reading = 0;
        int afterRun = NOWHERE;
        int runEnd = NOWHERE;
        while (reading < pattern.length) {
            if (pattern[reading] == anyRun) {
                reading++;
                if (reading == pattern.length) {
                    return upTo;
                }
                afterRun = reading;
                runEnd = at;
            } else if (at < upTo && matchesOne(within[at], pattern[reading], mindingCase)) {
                at++;
                reading++;
            } else if (afterRun != NOWHERE && runEnd < upTo) {
                runEnd++;
                at = runEnd;
                reading = afterRun;
            } else {
                return NOWHERE;
            }
        }
        return at;
    }

    private Wildcards chooseFrom(int[] characters) {
        return new Wildcards(
                characters.length == 0 ? anyRun : characters[0],
                characters.length < 2 ? oneCharacter : characters[1]);
    }

    private boolean matchesOne(int character, int wanted, boolean mindingCase) {
        return wanted == oneCharacter
                || character == wanted
                || !mindingCase && UnicodeCases.TABLES.areAlike(character, wanted);
    }
}
