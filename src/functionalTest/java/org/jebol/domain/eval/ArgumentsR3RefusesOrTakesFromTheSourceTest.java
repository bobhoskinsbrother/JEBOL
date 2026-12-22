package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ArgumentsR3RefusesOrTakesFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        String guarded = "either error? set/any 'r try [" + source + "] [form r/id] [mold :r]";
        interpreter.defineNewWordsIn(guarded);
        String answer = interpreter.display(interpreter.run(guarded));
        return answer.substring(1, answer.length() - 1);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("MAKE and TO read only the shapes R3 reads")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "make vector! ['integer! 8 2] ~ bad-make-arg",
            "make vector! [integer! 8 2] ~ #(int8! [0 0])",
            "make bitset! ['not 1] ~ invalid-arg",
            "make binary! [1 #{0203} {a} %b #{}] ~ #{0102036162}",
            "to binary! [256] ~ out-of-range",
            "to binary! [a] ~ invalid-arg",
            "to binary! [[1]] ~ invalid-arg",
            "to binary! [1.5] ~ invalid-arg",
            "to char! 1.#NaN ~ invalid-char",
            "make {} 5000000000 ~ out-of-range"})
    void readsSpecs(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("APPEND to an object takes a word or a block of words and values")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "o: object [a: 1] append o 'a o/a ~ 1",
            "unset? get/any in append object [] 'a 'a ~ #(true)",
            "o: append/part object [] [a 1 b 2] 2 words-of o ~ [a]",
            "append object [] none ~ invalid-arg",
            "append object [] {a} ~ invalid-arg",
            "append object [] ['a 1] ~ invalid-arg",
            "append object [] first [(a b)] ~ invalid-arg",
            "append object [] make map! [a 1] ~ invalid-arg",
            "append object [] [self 1] ~ self-protected"})
    void appendsToObjects(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("SORT checks a block of columns before it compares anything")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "sort/skip/compare [2 1 4 0] 2 [2] ~ [4 0 2 1]",
            "sort/skip/compare [2 1 4 0] 2 [3] ~ invalid-arg",
            "sort/skip/compare [2 1 4 0] 2 [a] ~ invalid-arg",
            "sort/skip/compare {bcad} 2 [1] ~ feature-na",
            "sort/all/skip/compare [2 1 4 0] 2 [5] ~ [2 1 4 0]",
            "sort/all/skip/compare [2 1 4 0] 2 1 ~ bad-refines"})
    void checksColumns(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("ROUND/TO, MIN and MAX refuse kinds that do not mix")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "round/to 5 0:0:2 ~ invalid-arg",
            "round/to 5x5 0:0:2 ~ invalid-arg",
            "round/to 0:0:5 0 ~ zero-divide",
            "round/to 0:0:5 $2 ~ invalid-arg",
            "max 3 1x1 ~ 3x3",
            "min 1 1x100 ~ 1x1",
            "max 1x1 0.5 ~ invalid-arg"})
    void refusesMixedKinds(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("FIND, REMOVE and DIFFERENCE refuse a width or a length that means nothing")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "find/reverse/skip tail [a b c] 'a -2 ~ out-of-range",
            "find/skip [a b] 'a 0 ~ out-of-range",
            "equal? {acde} find/skip {acde} {a} -2 ~ #(true)",
            "find/skip {acde} {c} -2 ~ _",
            "find/skip {acde} {a} 0 ~ _",
            "find any-string! 1 ~ invalid-arg",
            "difference/skip [1 2] [3 4] 0 ~ out-of-range",
            "remove/part {abc} first {a} ~ invalid-part",
            "reflect first {a} 'words ~ cannot-use"})
    void refusesWidths(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("ICONV refuses bytes its character set does not define")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "iconv #{C3} 'utf8 ~ invalid-data",
            "iconv #{EDA080} 'utf8 ~ invalid-data",
            "iconv #{610062} 'utf-16le ~ invalid-data",
            "iconv #{6100000062} 'utf-32le ~ invalid-data",
            "iconv #{EFBFBD} 'utf8 {} == to string! #{EFBFBD} ~ #(false)",
            "iconv/to #{C5A1} 'utf8 'latin1 ~ invalid-data",
            "iconv/to #{61} 'utf8 'latin1 ~ #{61}"})
    void refusesUndefinedBytes(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("ENBASE of nothing is an empty string whatever the base")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "empty? enbase/part #{0401} 0 0 ~ #(true)",
            "enbase #{0401} 0 ~ invalid-arg"})
    void enbasesNothing(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("IN with a block passes over words that hold nothing and values that are not objects")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "in [a: true] 'a ~ _",
            "in [a 1] 'a ~ _",
            "o: object [a: 1] get in [zz o] 'a ~ 1"})
    void searchesBlocksOfObjects(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("A map can hold itself as a key and as a value")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "m: make map! [] poke m m 2 length? m ~ 1",
            "m: make map! [] poke m m 2 pick m m ~ 2"})
    void holdsMapsInThemselves(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("A parameter the caller has nothing for holds none, whatever type it declares")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "catch/all/with [throw/name 1 'foo] func [v n more [integer!]] [more] ~ _",
            "last-seen: 1 sort/compare [2 1] func [a b more] [last-seen: more a < b] last-seen ~ _"})
    void fillsParametersWithNone(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("UTF-16 and UTF-32 with no byte order named are little-endian unless a mark says otherwise")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "(iconv #{6500} 'UTF-16) == {e} ~ #(true)",
            "(iconv #{FEFF0065} 'UTF-16) == {e} ~ #(true)",
            "(iconv #{FFFE6500} 'UTF-16) == {e} ~ #(true)",
            "(iconv #{65000000} 4) == {e} ~ #(true)",
            "(iconv #{0000FEFF00000065} 'UTF-32) == {e} ~ #(true)",
            "error? try [iconv #{00000065} 'UTF-32] ~ #(true)",
            "iconv/to #{65} 'UTF-8 'UTF-16 ~ #{FFFE6500}",
            "iconv/to #{65} 'UTF-8 'UTF-32 ~ #{FFFE000065000000}",
            "iconv/to #{65} 'UTF-8 'UTF-16LE ~ #{6500}",
            "(iconv #{FEFFFFFD} 'UTF-16) == to string! #{EFBFBD} ~ #(true)"})
    void readsByteOrderMarks(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("ENBASE refuses an unknown base and CONSTRUCT and APPEND leave nothing unset")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "e: try [enbase {} 7] e/id ~ invalid-arg",
            "(enbase/part {a} 7 0) == {} ~ #(true)",
            "e: try [append/dup [] 1 9999999999] e/id ~ out-of-range",
            "e: try [insert/dup {} {a} -9999999999] e/id ~ out-of-range",
            "e: try [change/dup [1] 1 9999999999] e/id ~ out-of-range",
            "none? get in construct/only [a:] 'a ~ #(true)",
            "words-of construct/only [a: none:] ~ [a none]",
            "get in construct/only/with [a:] make object! [a: 3] 'a ~ 3",
            "(body-of append/dup make object! [] -1 0) == [] ~ #(true)",
            "(body-of append/dup make object! [] [a and 1] 10) == [a: and] ~ #(true)"})
    void refusesAndFillsAsR3Does(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("REFLECT of a date reads the fields QUERY reads")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "reflect 1-Jan-2000 'year ~ 2000",
            "reflect 1-Jan-2000/10:20 'hour ~ 10",
            "reflect 1-Jan-2000 'spec ~ 1-Jan-2000",
            "query 1-Jan-2000 'spec ~ 1-Jan-2000",
            "first reflect 1-Jan-2000 'words ~ year",
            "unset? reflect 1-Jan-2000 'zork ~ #(true)"})
    void readsDateFields(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("DO/NEXT of text runs its first expression and gives back the rest")
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "do/next {1 + 1 5} 'code ~ 2",
            "do/next {1 + 1 5} 'code code ~ [5]",
            "do/next 5 'code code ~ _"})
    void stepsThroughText(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
