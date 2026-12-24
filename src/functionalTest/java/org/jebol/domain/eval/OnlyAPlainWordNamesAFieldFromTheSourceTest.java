package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class OnlyAPlainWordNamesAFieldFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a lit-word, set-word, get-word, refinement or issue names no field of a gob, time, image, vector, event, struct, pair, email, binary or string")
    @CsvSource(delimiter = '|', textBlock = """
            g: make gob! [size: 5x5] g/'size                           | [invalid-path g/'size]
            g: make gob! [size: 5x5] g/(first [size:])                 | [invalid-path g/(first [size:])]
            g: make gob! [size: 5x5] g/(quote /size)                   | [invalid-path g/(quote /size)]
            g: make gob! [size: 5x5] g/(quote #size)                   | [invalid-path g/(quote #size)]
            g: make gob! [size: 5x5] g/'size: 9x9                      | [invalid-path g/'size:]
            g: make gob! [size: 5x5] g/'foo: 9x9                       | [invalid-path g/'foo:]
            t: 1:02:03 t/'hour                                         | [invalid-path t/'hour]
            t: 1:02:03 t/(quote /second)                               | [invalid-path t/(quote /second)]
            t: 1:02:03 t/'minute: 5                                    | [invalid-path t/'minute:]
            t: 1:02:03 pick t first [hour:]                            | [invalid-path 1:02:03]
            t: 1:02:03 pick t quote /hour                              | [invalid-path 1:02:03]
            i: make image! 2x2 i/'rgb                                  | [invalid-path i/'rgb]
            i: make image! 2x2 i/(quote #size)                         | [invalid-path i/(quote #size)]
            i: make image! 2x2 i/'rgb: #{010203}                       | [invalid-path i/'rgb:]
            i: make image! 2x2 i/'size: 2x2                            | [invalid-path i/'size:]
            v: make vector! [int8! [1 2]] v/'min                       | [invalid-path v/'min]
            v: make vector! [int8! [1 2]] v/(first [length:])          | [invalid-path v/(first [length:])]
            v: make vector! [int8! [1 2]] pick v quote /length         | [invalid-path #(int8! [1 2])]
            v: make vector! [int8! [1 2]] pick v quote /foo            | [invalid-path #(int8! [1 2])]
            e: make event! [type: 'down offset: 1x2] e/'type           | [invalid-path e/'type]
            e: make event! [type: 'down offset: 1x2] e/(quote /offset) | [invalid-path e/(quote /offset)]
            e: make event! [type: 'down offset: 1x2] e/'offset: 3x3    | [invalid-path e/'offset:]
            s: make struct! [a [int32!]] s/'a                          | [invalid-path s/'a]
            s: make struct! [a [int32!]] s/(quote #a)                  | [invalid-path s/(quote #a)]
            s: make struct! [a [int32!]] s/'a: 7                       | [invalid-path s/'a:]
            p: 1x2 p/'x                                                | [invalid-path p/'x]
            p: 1x2 p/(quote /y)                                        | [invalid-path p/(quote /y)]
            p: 1x2 p/'x: 7                                             | [invalid-path p/'x:]
            m: a@b.c m/'user                                           | [invalid-path m/'user]
            m: a@b.c m/(quote /host)                                   | [invalid-path m/(quote /host)]
            m: a@b.c m/'user: "q"                                      | [invalid-path m/'user:]
            b: copy #{0102} b/'length                                  | [invalid-path b/'length]
            b: copy #{0102} b/(first [size:])                          | [invalid-path b/(first [size:])]
            b: copy #{0102} b/'length: 5                               | [invalid-path b/'length:]
            s: copy "ab" s/'length                                     | [invalid-path s/'length]
            s: copy "ab" s/(quote #width)                              | [invalid-path s/(quote #width)]
            s: copy "ab" s/'length: 5                                  | [invalid-path s/'length:]
            """)
    void refusesOtherKindsOfWord(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("PICK of a pair or a block names the word it refuses")
    @CsvSource(delimiter = '|', textBlock = """
            pick 1x2 first [x:]                                        | [invalid-arg x:]
            pick 1x2 quote /y                                          | [invalid-arg /y]
            pick [a 1 b 2] 'a                                          | [invalid-arg a]
            """)
    void pickRefusesThemToo(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a plain word does, and in an object, a map or a block any kind of word")
    @CsvSource(delimiter = '|', textBlock = """
            o: context [a: 1] o/'a                                     | 1
            o: context [a: 1] o/(quote /a)                             | 1
            m: make map! [a 1] m/'a                                    | 1
            b: [a 1 b 2] b/'a                                          | 1
            b: [a 1 b 2] b/(quote /b)                                  | 2
            t: 1:02:03 t/hour                                          | 1
            i: make image! 2x2 i/size                                  | 2x2
            p: 1x2 pick p 'x                                           | 1.0
            """)
    void takesWhatNamesAField(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
