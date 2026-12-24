package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class BincodeWritesEachKindOfValueFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a code writes every kind of value it takes")
    @CsvSource(delimiter = '|', textBlock = """
            b: binary/write 16 [ui16 #"漢" ui8 #"a"] b/buffer         | #{6F2261}
            b: binary/write 16 [ui32 #"漢" si64 #"漢" ui64le #"a"] b/buffer | #{00006F220000000000006F226100000000000000}
            b: binary/write 16 [bytes @ab bytes <cd> bytes %e] b/buffer | #{6162636465}
            b: binary/write 16 [#{01} "ab" %cd http://e a@b ui8 5] b/buffer | #{0161626364687474703A2F2F6561406205}
            b: binary/write 16 [bytes "é漢" "é"] b/buffer           | #{C3A9E6BCA2C3A9}
            b: binary/write 16 [ui8bytes "é漢"] b/buffer             | #{05C3A9E6BCA2}
            b: binary/write 16 [ui16bytes "ab" ui16lebytes "ab" ui16bebytes "ab"] b/buffer | #{000261620200616200026162}
            b: binary/write 16 [ui32 -1 ui32 -4294967295] b/buffer     | #{FFFFFFFF00000001}
            b: binary/write 16 [vint 9223372036854775807] b/buffer     | #{007FFFFFFFFFFFFFFF}
            b: binary/write 16 [encodedu64 -1] b/buffer                | #{FFFFFFFFFFFFFFFFFF01}
            b: binary/write 16 [msdos-time 100:20:31] b/buffer         | #{8F22}
            b: binary/write 16 [msdos-time -10:20:31] b/buffer         | #{90B5}
            b: binary/write #{} [f16 0.3 f16 65519 f16 65520 f16 -65536 f16 6.2e-5] b/buffer | #{CC34FF7BFF7BFFFB1004}
            c: 'ui8 b: binary/write 16 [:c 5] b/buffer                 | #{05}
            """)
    void writesTheKindsACodeTakes(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a value or a code BINARY cannot write is refused by name")
    @CsvSource(delimiter = '|', textBlock = """
            b: binary/write 16 [ui8 #"漢"]                            | [out-of-range #"漢"]
            b: binary/write 16 [@ab]                                   | [dialect bincode]
            b: binary/write 16 [ui8 (1 + 2)]                           | [dialect bincode]
            b: binary/write 16 [f32 5%]                                | [dialect bincode]
            b: binary/write 16 [bytes 5]                               | [dialect bincode]
            c: 7 binary/write 16 [:c]                                  | [dialect bincode]
            n: 300 b: binary/write 16 [ui8 :n]                         | [out-of-range 300]
            o: object [c: 'ui8] b: binary/write 16 [:o/c 5]            | [dialect bincode]
            b: binary/write 16 [si16le 5]                              | [dialect bincode]
            b: binary/write 16 [length 5]                              | [dialect bincode]
            b: binary/write 16 [skip 1]                                | [dialect bincode]
            b: binary/write 16 [string "a"]                            | [dialect bincode]
            b: binary/write 16 [pad -1]                                | [invalid-arg -1]
            b: binary/write 16 [ui32 -4294967296]                      | [out-of-range -4294967296]
            b: binary/write 16 [encodedu32 4294967296]                 | [out-of-range 4294967296]
            """)
    void refusesTheOthers(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
