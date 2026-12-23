package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ConstructFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Nested
    @DisplayName("Do_Construct: the seven words that become values")
    class NamedConstants {

        @Test
        @DisplayName("the three spellings of true all become true")
        void readTheTruthfulWords() {
            assertThat(answerTo("(get in construct [a: true] 'a) = true")).isEqualTo("#(true)");
            assertThat(answerTo("(get in construct [a: on] 'a) = true")).isEqualTo("#(true)");
            assertThat(answerTo("(get in construct [a: yes] 'a) = true")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("the three spellings of false all become false")
        void readTheFalseWords() {
            assertThat(answerTo("(get in construct [a: false] 'a) = false"))
                    .isEqualTo("#(true)");
            assertThat(answerTo("(get in construct [a: off] 'a) = false")).isEqualTo("#(true)");
            assertThat(answerTo("(get in construct [a: no] 'a) = false")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("all six answer a logic rather than a word")
        void areLogics() {
            assertThat(answerTo("logic? get in construct [a: true] 'a")).isEqualTo("#(true)");
            assertThat(answerTo("logic? get in construct [a: on] 'a")).isEqualTo("#(true)");
            assertThat(answerTo("logic? get in construct [a: yes] 'a")).isEqualTo("#(true)");
            assertThat(answerTo("logic? get in construct [a: false] 'a")).isEqualTo("#(true)");
            assertThat(answerTo("logic? get in construct [a: off] 'a")).isEqualTo("#(true)");
            assertThat(answerTo("logic? get in construct [a: no] 'a")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("NONE becomes none")
        void readTheEmptyWord() {
            assertThat(answerTo("none? get in construct [a: none] 'a")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("any other word stays a word")
        void leaveEverythingElseAlone() {
            assertThat(answerTo("word? get in construct [a: b] 'a")).isEqualTo("#(true)");
            assertThat(answerTo("(get in construct [a: b] 'a) = 'b")).isEqualTo("#(true)");
            assertThat(answerTo("word? get in construct [a: print] 'a"))
                    .as("even a word naming a function is not run")
                    .isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("Do_Construct: what keeps the shape it was written in")
    class LiteralShapes {

        @Test
        @DisplayName("a lit-word stays a lit-word")
        void litWords() {
            assertThat(answerTo("lit-word? get in construct [a: 'b] 'a")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a get-word stays a get-word")
        void getWords() {
            assertThat(answerTo("get-word? get in construct [a: :b] 'a")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("the three kinds of path each keep their own type")
        void paths() {
            assertThat(answerTo("path? get in construct [a: b/c] 'a")).isEqualTo("#(true)");
            assertThat(answerTo("lit-path? get in construct [a: 'b/c] 'a"))
                    .isEqualTo("#(true)");
            assertThat(answerTo("get-path? get in construct [a: :b/c] 'a"))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("an ordinary value is itself")
        void keepPlainValues() {
            assertThat(answerTo("(get in construct [a: 1] 'a) = 1")).isEqualTo("#(true)");
            assertThat(answerTo("(get in construct [a: \"x\"] 'a) = \"x\""))
                    .isEqualTo("#(true)");
            assertThat(answerTo("(get in construct [a: [1 2]] 'a) = [1 2]"))
                    .isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("Do_Construct: set-words")
    class SetWords {

        @Test
        @DisplayName("several set-words in a row all take the value that follows")
        void cascade() {
            assertThat(answerTo("""
                    o: construct [a: b: 1]
                    all [1 = get in o 'a  1 = get in o 'b]
                    """)).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a set-word with nothing after it is left holding nothing")
        void handleADanglingSetWord() {
            assertThat(answerTo("not none? find words-of construct [a:] 'a"))
                    .as("the field exists")
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a value with no set-word before it is dropped")
        void dropAValueWithNowhereToGo() {
            assertThat(answerTo("(length? words-of construct [1 2 a: 3]) = 1"))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("an empty block gives an empty object")
        void handleTheDegenerateBlock() {
            assertThat(answerTo("empty? words-of construct []")).isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("/only takes every word literally")
    class OnlyRefinement {

        @Test
        @DisplayName("the seven words stay words")
        void substitutesNothing() {
            assertThat(answerTo("word? get in construct/only [a: true] 'a"))
                    .isEqualTo("#(true)");
            assertThat(answerTo("word? get in construct/only [a: false] 'a"))
                    .isEqualTo("#(true)");
            assertThat(answerTo("word? get in construct/only [a: on] 'a")).isEqualTo("#(true)");
            assertThat(answerTo("word? get in construct/only [a: off] 'a"))
                    .isEqualTo("#(true)");
            assertThat(answerTo("word? get in construct/only [a: yes] 'a"))
                    .isEqualTo("#(true)");
            assertThat(answerTo("word? get in construct/only [a: no] 'a")).isEqualTo("#(true)");
            assertThat(answerTo("word? get in construct/only [a: none] 'a"))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("everything else is unaffected")
        void stillKeepsTheShapes() {
            assertThat(answerTo("word? get in construct/only [a: b] 'a")).isEqualTo("#(true)");
            assertThat(answerTo("lit-word? get in construct/only [a: 'b] 'a"))
                    .isEqualTo("#(true)");
            assertThat(answerTo("path? get in construct/only [a: b/c] 'a"))
                    .isEqualTo("#(true)");
            assertThat(answerTo("lit-path? get in construct/only [a: 'b/c] 'a"))
                    .isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("Scan_Net_Header: CONSTRUCT of a string")
    class FromAHeader {

        @Test
        @DisplayName("one field per line, and the value is text")
        void readsOneField() {
            assertThat(answerTo("[\"1\"] = values-of construct \"a: 1\"")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a binary is read the same way")
        void readsFromABinary() {
            assertThat(answerTo("[\"1\"] = values-of construct to-binary \"a: 1\""))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a newline starts the next field")
        void severalFields() {
            assertThat(answerTo("[\"1\" \"yes\"] = values-of construct \"a: 1^/b: yes\""))
                    .as("and YES is text here, not a logic")
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("without a newline it is all one value")
        void handlesTheOffPointForAField() {
            assertThat(answerTo("[\"1 b: yes\"] = values-of construct \"a: 1 b: yes\""))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a line that begins with whitespace continues the one before")
        void joinsContinuationLines() {
            assertThat(answerTo("[\"a b c\"] = values-of construct \"f: a b^M^/ c\""))
                    .isEqualTo("#(true)");
            assertThat(answerTo("[\"a b c\"] = values-of construct \"f: a b^M^/    c\""))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a name written more than once holds its values in a block, in the order they came")
        void gathersARepeatedName() {
            assertThat(answerTo("[Set-Cookie: [{a=1} {b=2} {c}] X: {y}] = body-of construct "
                    + "{Set-Cookie: a=1^M^/X: y^M^/Set-Cookie: b=2^M^/Set-Cookie: c^M^/}")).isEqualTo("#(true)");
            assertThat(answerTo("[{1} {2}] = get in construct/with {A: 1^/A: 2} object [a: {p}] 'a"))
                    .isEqualTo("#(true)");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "A: 1^M^/^M^/B: 2", "A: 1^/^/B: 2", "A: 1^/words with no colon^/B: 2", "A: 1^/B^/B: 2",
                "A: 1^/B : 2^/B: 2", "A: 1^/1B: 2^/B: 2", "A: 1^/_b: 2^/B: 2", "A: 1^/B+C: 2^/B: 2",
                "A: 1^/;c^/B: 2", "A: 1^@2^/B: 2"})
        @DisplayName("the header ends at the first line that is no field, so nothing after a blank line is read")
        void endsAtTheFirstLineThatIsNoField(String header) {
            assertThat(answerTo("[a: {1}] = body-of construct {" + header + "}")).isEqualTo("#(true)");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "A: 1^MB: 2                 | [a: {1} b: {2}]",
                "A:   1  ^M^/B:^M^/C:^M^/ 3 | [a: {1  } b: {} c: { 3}]",
                "^M^/ ^-A: 1^M^/ B: 2^M^/   | [a: {1 B: 2}]",
                "A:^-1^/^-2^/ ^- 3^/        | [a: {1 2 3}]",
                "a.b-c_d: 1                 | [a.b-c_d: {1}]"})
        @DisplayName("a lone return ends a line, and a value loses its leading blanks and keeps its trailing ones")
        void readsBlanksAndLineBreaksAsRebolDoes(String header, String fields) {
            assertThat(answerTo(fields + " = body-of construct {" + header + "}")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("an empty string gives an empty object")
        void handlesTheDegenerateHeader() {
            assertThat(answerTo("empty? words-of construct \"\"")).isEqualTo("#(true)");
        }
    }
}
