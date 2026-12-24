package org.jebol.domain.eval;

import org.jebol.domain.value.UnicodeCases;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

final class WildcardSearch {

    record Found(int start, int end) {
    }

    private static final int NO_RUN_YET = 0;

    private final int[] within;
    private final int[] pattern;
    private final Wildcards wildcards;
    private final boolean mindingCase;
    private int tail;
    private int trying;
    private int start;

    WildcardSearch(int[] within, int[] pattern, Wildcards wildcards, boolean mindingCase) {
        this.within = within;
        this.pattern = pattern;
        this.wildcards = wildcards;
        this.mindingCase = mindingCase;
    }

    Optional<Found> find(int lowest, int from, int upTo, int step, boolean onlyThere) {
        tail = upTo;
        start = 0;
        for (trying = from; trying >= lowest && trying < tail; trying += step) {
            Optional<Attempt> attempt = beginAttempt();
            if (attempt.isPresent()) {
                Outcome outcome = attempt.get().run();
                if (outcome == Outcome.REACHED_TAIL_IN_RUN) {
                    return Optional.of(new Found(start, step > 0 ? tail : start));
                }
                if (outcome == Outcome.MATCHED) {
                    return Optional.of(new Found(start, attempt.get().at));
                }
                if (outcome == Outcome.RAN_OUT_IN_RUN) {
                    return Optional.empty();
                }
            }
            if (onlyThere) {
                break;
            }
        }
        return Optional.empty();
    }

    private Optional<Attempt> beginAttempt() {
        if (pattern[0] == wildcards.anyRun()) {
            return Optional.of(new Attempt(trying, 0));
        }
        start = trying;
        return pattern[0] == wildcards.oneCharacter() || isSame(within[trying], pattern[0])
                ? Optional.of(new Attempt(trying + 1, 1))
                : Optional.empty();
    }

    private boolean isSame(int character, int wanted) {
        return character == wanted
                || comparesWithoutCase(character, wanted)
                && UnicodeCases.TABLES.toLower(character) == UnicodeCases.TABLES.toLower(wanted);
    }

    private boolean comparesWithoutCase(int character, int wanted) {
        return !mindingCase && character < UnicodeCases.TABLE_SIZE && wanted < UnicodeCases.TABLE_SIZE;
    }

    private static int countOctets(int codepoint) {
        return new String(Character.toChars(codepoint)).getBytes(StandardCharsets.UTF_8).length;
    }

    private enum Outcome {
        MATCHED, MISSED, REACHED_TAIL_IN_RUN, RAN_OUT_IN_RUN
    }

    private final class Attempt {

        private int at;
        private int reading;
        private int afterRun = NO_RUN_YET;

        private Attempt(int at, int reading) {
            this.at = at;
            this.reading = reading;
        }

        private Outcome run() {
            while (reading < pattern.length && at < tail) {
                int wanted = pattern[reading];
                if (wanted == wildcards.anyRun()) {
                    skipWildcards();
                    if (reading == pattern.length) {
                        return Outcome.REACHED_TAIL_IN_RUN;
                    }
                    afterRun = reading;
                    if (!skipToCharacterAfterRun()) {
                        return Outcome.RAN_OUT_IN_RUN;
                    }
                } else if (wanted != wildcards.oneCharacter() && !isSame(within[at], wanted)) {
                    if (afterRun == NO_RUN_YET) {
                        return Outcome.MISSED;
                    }
                    reading = afterRun;
                    boolean takesNextAsMatched = !comparesWithoutCase(within[at], wanted)
                            && countOctets(wanted) == countOctets(pattern[afterRun]);
                    if (!takesNextAsMatched && !skipToCharacterAfterRun()) {
                        return Outcome.RAN_OUT_IN_RUN;
                    }
                }
                at++;
                reading++;
            }
            return reading == pattern.length ? Outcome.MATCHED : Outcome.MISSED;
        }

        private void skipWildcards() {
            while (reading < pattern.length
                    && (pattern[reading] == wildcards.anyRun() || pattern[reading] == wildcards.oneCharacter())) {
                reading++;
            }
        }

        private boolean skipToCharacterAfterRun() {
            while (at < tail && !isSame(within[at], pattern[afterRun])) {
                trying++;
                at++;
            }
            return at < tail;
        }
    }
}
