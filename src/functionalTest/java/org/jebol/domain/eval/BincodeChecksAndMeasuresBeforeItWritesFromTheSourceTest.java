package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class BincodeChecksAndMeasuresBeforeItWritesFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a write is checked and measured first, then made item by item")
    @CsvSource(delimiter = '|', textBlock = """
            b: binary 16 try [binary/write b [ui8 1 ui8 none]] reduce [b/buffer index? b/buffer-write] | [#{} 1]
            b: binary 16 try [binary/write b [ui8 1 ui8 300]] reduce [b/buffer index? b/buffer-write] | [#{0100} 2]
            b: binary 16 try [binary/write b [ui8 1 ui8 300 ui8 2]] reduce [b/buffer index? b/buffer-write] | [#{010000} 2]
            x: 5 b: binary 16 try [binary/write b [ui8 1 x: ui8 none]] x | 2
            end: 0 b: binary/write 16 [ui8 :end ui8 1 ui8 2 end:] b/buffer | #{040102}
            o: [1 2 3] n: 0 b: binary/write 16 [ui8 :o/(n: n + 1)] reduce [n b/buffer] | [2 #{02}]
            x: 5 y: 6 binary/write 16 [ui16 1 x: y: ui8 1] reduce [x y] | [3 3]
            b: binary/write 16 [encodedu32 -1 ui8 5] reduce [b/buffer index? b/buffer-write] | [#{FFFFFFFF0F050000000000} 7]
            b: binary/write 16 [ui8 1 at 5 ui8 2 at 1 ui8 3] reduce [b/buffer index? b/buffer-write] | [#{0300000002} 2]
            b: binary/write 16 [ui8 1 at 5] reduce [b/buffer index? b/buffer-write] | [#{01000000} 5]
            b: binary/write 16 [] b/buffer                             | #{}
            b: binary 2 loop 20 [binary/write b [ui32 1]] length? b/buffer | 80
            """)
    void writesInTwoPasses(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
