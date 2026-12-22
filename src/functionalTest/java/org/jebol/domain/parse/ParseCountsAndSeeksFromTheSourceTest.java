package org.jebol.domain.parse;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ParseCountsAndSeeksFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        String guarded = "either error? set/any 'r try [" + source + "] [form r/id] [mold :r]";
        interpreter.defineNewWordsIn(guarded);
        String answer = interpreter.display(interpreter.run(guarded));
        return answer.substring(1, answer.length() - 1);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("A count takes one item, and a third integer is that item rather than a count")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse [2 2] [1 2 2] ~ #(true)",
            "parse [2] [1 1 2] ~ #(true)",
            "n: 2 parse [2 2] [1 2 n] ~ #(true)",
            "parse [2 2] [2 2] ~ parse-end",
            "parse [a] [1 :a] ~ #(true)"})
    void takesOneItem(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("A count replaces the bounds of the repeat before it")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse {a} [some 1 {a}] ~ #(true)",
            "parse {aaa} [some 1 {a}] ~ #(false)",
            "parse {b} [opt 1 {a} {b}] ~ #(false)",
            "parse {aa} [5 2 {a}] ~ #(true)",
            "parse {aa} [3 0 skip {aa}] ~ #(true)"})
    void replacesTheRepeatsBounds(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("A count refuses a command that is not a match, once it has a round to run")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse [a b] [2 opt 'a 'b] ~ parse-rule",
            "parse {ab} [0 and {a} {ab}] ~ #(false)",
            "parse {ab} [0 = {a}] ~ parse-rule",
            "parse {ab} [1 quote {a}] ~ #(false)",
            "parse {abc} [1 to 3 skip] ~ #(true)",
            "parse [x: 1] [1 quote x: integer!] ~ #(true)"})
    void refusesCommandsThatDoNotMatch(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("TO and THRU an integer go to that place, or to the tail when there is none")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse {abc} [to 2 {bc}] ~ #(true)",
            "parse [5 7 3] [thru 1 7 3] ~ parse-end",
            "parse [5 7 3] [thru 1 skip skip] ~ #(true)",
            "parse {abc} [to 100] ~ #(true)",
            "parse {abc} [to 0] ~ #(true)"})
    void goesToPlaces(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("TO and THRU a single target refuse what the input cannot hold")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse {abc} [to: end] ~ parse-command",
            "parse {abc} [to end:] ~ parse-rule",
            "parse {abc} [to 'end] ~ parse-rule",
            "parse {abc} [to (1)] ~ parse-rule",
            "parse [a end] [to 'end skip] ~ #(true)",
            "parse [1 2] [to (2) skip] ~ #(true)"})
    void refusesTargets(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("CASE and NO-CASE last when the parse moves, and a block of targets over bytes is always exact")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse #{6162} [no-case {A} e: :e {B}] ~ #(true)",
            "parse {ab} [case e: :e {A} {B}] ~ #(false)",
            "parse/case {ab} [no-case e: :e {A} {B}] ~ #(true)",
            "parse #{6162} [no-case to {B} skip] ~ #(true)",
            "parse #{6162} [no-case thru [#{42}]] ~ #(false)",
            "parse #{6162} [no-case thru [#{62}]] ~ #(true)"})
    void keepsTheCaseMode(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("TO and THRU a block look for one target at a time, each with an action of its own")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "parse {abc} [thru [{x} | {b}] {c}] ~ #(true)",
            "parse {abc} [to [{x} | end]] ~ #(true)",
            "parse {abc} [thru [{b} (z: 5) | {c}] {c}] z ~ 5",
            "parse {abc} [thru [98] {c}] ~ #(true)",
            "parse {a<b>c} [to [<b>] {<b>c}] ~ #(true)",
            "parse [a b c] [thru ['b] 'c] ~ #(true)",
            "o: object [r: {b}] parse {abc} [thru [o/r] {c}] ~ #(true)",
            "parse {abc} [thru []] ~ #(false)",
            "parse {abc} [thru [{b} {c}]] ~ parse-rule",
            "parse {abc} [thru [skip]] ~ parse-rule",
            "parse {a} [thru [{b} | none]] ~ parse-rule",
            "parse {abc} [thru [[{b}]]] ~ parse-rule",
            "parse [a b] [thru ['b | [a]]] ~ parse-rule",
            "parse #{0102} [thru [{a}]] ~ parse-rule",
            "parse #{6162} [thru [#{61}] skip] ~ #(true)"})
    void looksForOneTargetAtOnce(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
