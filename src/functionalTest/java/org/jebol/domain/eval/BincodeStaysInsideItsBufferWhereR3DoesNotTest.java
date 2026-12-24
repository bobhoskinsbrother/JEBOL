package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class BincodeStaysInsideItsBufferWhereR3DoesNotTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a read that needs bytes past the end is refused")
    @CsvSource(delimiter = '|', textBlock = """
            binary/read #{01} 'ui8bytes                | [out-of-range ui8bytes]
            binary/read #{00000005AABB} 'ui32bytes     | [out-of-range ui32bytes]
            binary/read #{84FF} 'length                | [out-of-range length]
            binary/read #{A5C3} [ub 17]                | [out-of-range 17]
            binary/read #{A5} [ui8 sb 1]               | [out-of-range 1]
            binary/read #{80} 'encodedu32              | [out-of-range encodedu32]
            binary/read #{01} 'vint                    | [out-of-range vint]
            """)
    void refusesBytesPastTheEnd(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a position never passes the end")
    @CsvSource(delimiter = '|', textBlock = """
            binary/read #{61} [string index length?]                | ["a" 2 0]
            binary/read #{0102030405} [skip 5 pad 8 index]          | [6]
            binary/read #{A5} [skipbits 5 skipbits 5 index]         | [2]
            """)
    void stopsAtTheEnd(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("numbers, texts and dates R3 loses are kept or are none")
    @CsvSource(delimiter = '|', textBlock = """
            binary/read #{A5C3E7F1} [ub 32]                         | [2781079537]
            binary/read #{A5C3E7F1} [sb 32]                         | [-1513887759]
            binary/read #{8501000000000000} 'length                 | 4294967296
            binary/read #{84FFFFFFFF} 'length                       | 4294967295
            binary/read #{00000001} [f16be f16be]                   | [0.0 5.9604644775390625e-8]
            select binary/write #{} [f16be 1.#INF f16be 1e-5] 'buffer | #{7C0000A7}
            binary/read #{61FF62} 'string-bytes                     | "a\uFFFDb"
            binary/read #{61FF00} 'string                           | "a\uFFFD"
            length? binary/read #{C3A900} 'string                   | 1
            binary/read #{00000000} 'msdos-datetime                 | _
            b: binary/write 16 [ui8 7 ui8 8] binary/init b none binary/write b [ui8 1 at 3] b/buffer | #{0100}
            b: binary/write 16 reduce ['ui8bytes append/dup copy {} {a} 255] length? b/buffer        | 256
            e: try [binary/write 16 reduce ['ui8bytes append/dup copy {} {a} 256]] e/id              | out-of-range
            """)
    void keepsWhatIsLost(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a number too large to write, or a value that is no date, is refused")
    @CsvSource(delimiter = '|', textBlock = """
            binary/write 16 [vint -1]                                   | [out-of-range -1]
            binary/write 16 [msdos-datetime 10:20:30]                   | [dialect bincode]
            binary/read #{0102} 4294967297                              | [out-of-range 4294967297]
            binary 4294967296                                           | [out-of-range 4294967296]
            binary/write 16 [at 2147483647 ui8 1]                       | [no-memory _]
            """)
    void refusesWhatCannotBeWritten(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a binary, a block and a word of the script's are left as they were")
    @CsvSource(delimiter = '|', textBlock = """
            s: #{0102} b: binary s protect s try [binary/write b [ui8 9]] s              | #{0102}
            s: #{0102} b: binary s protect s try [binary/init b #{09}] s                 | #{0102}
            t: protect copy [a] try [binary/read/into #{01} 'ui8 t] t                    | [a]
            index: 7 try [binary/write 16 [x: index ui8 1]] index                        | 7
            """)
    void leavesTheScriptsOwnAlone(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("an object that is no BINARY context cannot be read or written")
    @CsvSource(delimiter = '|', textBlock = """
            binary/read make object! [a: 1] 'ui8
            binary/write make object! [a: 1] [ui8 1]
            binary/init make object! [a: 1] none
            """)
    void refusesAnotherObject(String source) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id type? e/arg1]"))
                .isEqualTo("[invalid-arg #(object!)]");
    }
}
