package org.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class RandomSecureCannotBePredictedTest {

    private static final String THREE_NUMBERS = """
            mold reduce [
                random/secure 9223372036854775807
                random/secure 9223372036854775807
                random/secure 9223372036854775807
            ]""";

    private static String run(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("two programs draw different numbers")
    void differsBetweenPrograms() {
        assertThat(run(THREE_NUMBERS)).isNotEqualTo(run(THREE_NUMBERS));
    }

    @Test
    @DisplayName("a seed does not choose what is drawn")
    void ignoresASeed() {
        String seeded = "random/seed 1 " + THREE_NUMBERS;

        assertThat(run(seeded)).isNotEqualTo(run(seeded));
    }

    @Test
    @DisplayName("drawing one does not move the numbers a seed does choose")
    void leavesTheSeededNumbersAlone() {
        assertThat(run("random/seed 1 a: random 1000000 random/seed 1 random/secure 100 a = random 1000000"))
                .isEqualTo("#(true)");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "x: random/secure 100 all [integer? x x >= 1 x <= 100]",
            "x: random/secure -10 all [x <= -1 x >= -10]",
            "0 = random/secure 0",
            "x: random/secure 1.0 all [decimal? x x >= 0.0 x <= 1.0]",
            "x: random/secure 100% all [percent? x x >= 0% x <= 100%]",
            "tuple? random/secure 1.2.3",
            "x: random/secure 10x20 all [x/x >= 1 x/x <= 10 x/y >= 1 x/y <= 20]",
            "x: random/secure 1:00 all [time? x x >= 0:00 x <= 1:00]",
            "date? random/secure 1-Jan-2000/10:00",
            "logic? random/secure true",
            "char? random/secure to char! 122",
            "[1 2 3 4 5] = sort random/secure [1 2 3 4 5]",
            "{abcdef} = sort random/secure {abcdef}",
            "#{010203} = sort random/secure #{010203}",
            "find [1 2 3 4 5] random/secure/only [1 2 3 4 5]",
            "find {abcdef} random/secure/only {abcdef}",
            "10 = sum random/secure make vector! [integer! 8 [1 2 3 4]]",
    })
    @DisplayName("each datatype is drawn within its limit, a hundred times over")
    void drawsEachDatatypeWithinItsLimit(String source) {
        assertThat(run("all-within: true loop 100 [unless do [" + source + "][all-within: false]] all-within"))
                .isEqualTo("#(true)");
    }
}
