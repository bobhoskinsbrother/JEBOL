package dev.jebol.domain.parse;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ParseModifiersApplyOnceToTheirRuleFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        String guarded = "either error? set/any 'r try [" + source + "] [form r/id] [mold :r]";
        interpreter.defineNewWordsIn(guarded);
        String answer = interpreter.display(interpreter.run(guarded));
        return answer.substring(1, answer.length() - 1);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("KEEP, COPY and CHANGE act once on everything the repeated rule matched")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "[{ab}] = parse {ab} [collect some keep skip] ~ #(true)",
            "[{a} {b}] = map-each c parse {ab} [collect some keep pick skip] [form c] ~ #(true)",
            "s: {abcd} parse s [some change 2 skip {x}] {xcd} = s ~ #(true)",
            "parse {aab} [copy x some (1) {a} {b}] {aa} = x ~ #(true)"})
    void actsOnceOnTheWholeMatch(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("A modifier with no rule after it matches nothing and succeeds")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse {ab} [{ab} some] ~ #(true)",
            "parse {ab} [{ab} any] ~ #(true)",
            "parse {ab} [{ab} while] ~ #(true)",
            "parse {ab} [{ab} opt] ~ #(true)",
            "parse {ab} [{ab} not] ~ #(true)",
            "parse {ab} [{ab} ahead] ~ #(true)",
            "parse {ab} [{ab} then] ~ #(true)",
            "parse {ab} [{ab} remove] ~ #(true)",
            "parse {ab} [{ab} change] ~ #(true)",
            "parse {ab} [{ab} copy x] ~ #(true)",
            "parse {ab} [{ab} some | {x}] ~ #(true)",
            "parse {ab} [{ab} insert] ~ parse-end",
            "parse {ab} [{ab} 2] ~ parse-end",
            "parse {ab} [{ab} keep] ~ parse-end"})
    void succeedsWithNothingAfterIt(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("A paren or a set-word between a modifier and its rule leaves the modifier waiting")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse {aab} [some a: {a} {b}] ~ #(true)",
            "parse {ab} [remove (1) {a} {b}] ~ #(true)",
            "parse {ab} [not (1) {b} {ab}] ~ #(true)",
            "parse {abc} [change (1) {a} {x} to end] ~ #(true)",
            "z: 0 parse {aaa} [some (z: z + 1) {a}] z ~ 1"})
    void waitsPastParensAndMarks(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("KEEP raises for want of a COLLECT only once its rule has matched")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse {a} [keep {b} | skip] ~ #(true)",
            "parse {a} [keep skip] ~ parse-no-collect",
            "parse {a} [keep (1) skip] ~ parse-no-collect"})
    void keepRaisesOnceItHasSomething(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("A word holding a place in the input moves there, unless a modifier is waiting")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse s: {abcd} [skip p: skip p skip s2:] s2 = {cd} ~ #(true)",
            "b: [a b c] parse b [skip p: skip p 'b 'c] ~ #(true)",
            "b: [a b c] parse b [skip p: skip some p 'b 'c] ~ #(true)",
            "b: [a b c] parse b [skip p: skip copy x p] ~ parse-rule",
            "parse {abcd} [skip p: 2 skip remove and p skip] ~ parse-rule",
            "parse {abcd} [copy y :nowhere to end] ~ parse-series",
            "s8: none parse {abcd} [copy y :s8 to end] ~ parse-series"})
    void movesToMarks(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("Only the plain word | separates alternatives")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse {a} [{b} | {a}] ~ #(true)",
            "parse [|] ['|] ~ #(true)",
            "parse {a} [{a} |: {b}] ~ parse-command"})
    void separatesAlternativesByPlainBar(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("INTO takes a block of rules and nothing else")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse [[1]] [into [integer!]] ~ #(true)",
            "o: object [r: [integer!]] parse [[1]] [into o/r] ~ #(true)",
            "parse [{a}] [into (1)] ~ parse-rule",
            "w1: first [()] parse [()] [into w1] ~ parse-rule"})
    void intoTakesBlocks(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
