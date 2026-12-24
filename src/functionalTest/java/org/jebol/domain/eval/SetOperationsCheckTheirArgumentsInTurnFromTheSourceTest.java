package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class SetOperationsCheckTheirArgumentsInTurnFromTheSourceTest {

    private static String run(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String refusal(String source) {
        return run("either error? e: try [" + source + "] [reduce [e/id e/arg1 e/arg2]] ['no-error]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"union", "intersect", "difference", "exclude"})
    @DisplayName("two kinds of set are refused before the record size is looked at")
    void refusesTwoKindsBeforeRecordSize(String operation) {
        assertThat(refusal(operation + "/skip {} [1] 0")).contains("[expect-val #(string!) #(block!)]");
        assertThat(refusal(operation + "/skip #[a 1] {} -2")).contains("[expect-val #(map!) #(string!)]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"union", "intersect", "difference", "exclude"})
    @DisplayName("a record size under one is refused for every kind of set, those without records too")
    void refusesRecordSizeUnderOne(String operation) {
        assertThat(refusal(operation + "/skip [1] [2] 0")).contains("[out-of-range 0 _]");
        assertThat(refusal(operation + "/skip {a} {b} -1")).contains("[out-of-range -1 _]");
        assertThat(refusal(operation + "/skip #[a 1] #[b 1] 0")).contains("[out-of-range 0 _]");
        assertThat(refusal(operation + "/skip charset {a} charset {b} 0")).contains("[out-of-range 0 _]");
        assertThat(refusal(operation + "/skip make typeset! [integer!] make typeset! [url!] 0"))
                .contains("[out-of-range 0 _]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"union", "intersect", "difference", "exclude"})
    @DisplayName("so is one that 32 bits do not hold, and the largest they hold is not")
    void refusesRecordSizePastThirtyTwoBits(String operation) {
        assertThat(refusal(operation + "/skip {aabb} {} 2147483648")).contains("[out-of-range 2147483648 _]");
        assertThat(refusal(operation + "/skip [1 1 2 2] [] 3000000000")).contains("[out-of-range 3000000000 _]");
        assertThat(refusal(operation + "/skip [1 1 2 2] [] 2147483647")).isEqualTo("no-error");
        assertThat(refusal(operation + "/skip {aabb} {} 2147483647")).isEqualTo("no-error");
    }

    @Test
    @DisplayName("UNIQUE refuses the same sizes")
    void uniqueRefusesTheSameSizes() {
        assertThat(refusal("unique/skip [1] 0")).contains("[out-of-range 0 _]");
        assertThat(refusal("unique/skip charset {a} 0")).contains("[out-of-range 0 _]");
        assertThat(refusal("unique/skip {aabb} 2147483648")).contains("[out-of-range 2147483648 _]");
        assertThat(refusal("unique/skip {aabb} 2147483647")).isEqualTo("no-error");
    }

    @Test
    @DisplayName("DIFFERENCE of two dates takes no notice of a record size")
    void differenceOfDatesIgnoresRecordSize() {
        assertThat(run("difference/skip 1-1-2020 2-1-2020 0")).isEqualTo("-24:00");
    }

    @Test
    @DisplayName("and refuses what stands beside a date before the record size is looked at")
    void refusesWhatStandsBesideADate() {
        assertThat(refusal("difference 1-1-2020 {a}")).contains("[invalid-arg ").contains("a");
        assertThat(refusal("difference/skip {a} 1-1-2020 0")).contains("[invalid-arg ");
    }

    @Test
    @DisplayName("a map's records are its pairs, whatever size is asked for")
    void takesPairsOfAMap() {
        assertThat(run("#[a: 1 b: 1] = difference/skip #[a 1] #[b 1] 3")).isEqualTo("#(true)");
    }
}
