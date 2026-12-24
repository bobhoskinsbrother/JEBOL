package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ABincodeContextWorksInTheBinaryItIsGivenFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("writing, CROP and INIT change the binary the context was given")
    @CsvSource(delimiter = '|', textBlock = """
            s: #{010203} binary/write s [ui8 9] s                      | #{090203}
            s: #{010203} binary/write tail s [ui8 9] s                 | #{01020309}
            s: #{010203} b: binary next s binary/write b [ui8 9] reduce [s index? b/buffer index? b/buffer-write] | [#{010903} 2 3]
            s: #{010203} b: binary/write s #{0908070605} reduce [s b/buffer index? b/buffer-write] | [#{0908070605} #{0908070605} 6]
            s: #{01} b: binary s binary/write b [ui8 2] same? s b/buffer | #(true)
            s: #{0102} a: binary s b: binary tail s binary/write b [ui8 3] a/buffer | #{010203}
            b: binary 16 t: b/buffer binary/write b [ui8 1 ui8 2] t    | #{0102}
            b: binary 16 binary/write b [ui8 1] same? b/buffer head b/buffer-write | #(true)
            s: #{010203} b: binary s binary/read b [ui8 crop] reduce [s index? b/buffer] | [#{0203} 1]
            s: #{010203} b: binary tail s binary/read b [at 3 crop] reduce [s b/buffer index? b/buffer-write] | [#{03} #{03} 2]
            b: binary s: #{0102030405} binary/init b #{0908} s         | #{0908}
            b: binary s: #{0102030405} binary/init b none s            | #{}
            b: binary 16 binary/write b [ui8 1] t: b/buffer binary/init b none t | #{}
            b: binary 16 protected? b/buffer                           | #(true)
            b: binary #{} protected? b/buffer                          | #(false)
            s: protect #{010203} binary/read s 'ui8                    | 1
            """)
    void changesTheBinaryGiven(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a protected binary and a buffer of BINARY's own are not changed by a script")
    @CsvSource(delimiter = '|', textBlock = """
            b: binary 16 append b/buffer 1                             | [protected _]
            b: binary 16 binary/write b [ui8 1 ui8 2] binary/read b [ui8 crop] | [protected _]
            s: protect #{010203} binary/write s [ui8 1]                | [protected _]
            s: protect #{010203} b: binary s binary/read b [ui8 crop]  | [protected _]
            b: binary #{0102030405} binary/init b -1                   | [invalid-arg -1]
            b: binary #{0102030405} binary/init b 4294967295           | [invalid-arg 4294967295]
            """)
    void refusesAProtectedBuffer(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
