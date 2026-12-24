package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class BincodeReadsItemByItemFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("what was read before a failure is kept, and a code takes its count as it is given")
    @CsvSource(delimiter = '|', textBlock = """
            b: binary #{0102} try [binary/read b [ui8 ui32]] index? b/buffer | 2
            x: 5 b: binary #{0102} try [binary/read b [x: ui8 ui32]] x | 1
            b: binary #{0102} t: copy [a b] try [binary/read/into b [ui8 ui32] t] t | [1 a b]
            b: binary #{0102} t: copy [a b] binary/read/into b [ui8 ui8] next t t | [a 1 2 b]
            b: binary #{0102} t: copy [a b] index? binary/read/into b [ui8 ui8] next t | 4
            b: binary #{0102} binary/read b []                         | _
            b: binary #{0102} binary/read/with b 'at 2 index? b/buffer | 2
            b: binary #{0102} binary/read/with b 'bytes 1              | #{01}
            b: binary #{0102} binary/read/with b [ui8] 1               | [1]
            b: binary #{0102} binary/read b [#{02} ui8]                | [#(false) 1]
            b: binary #{0102} binary/read b [#{01} ui8]                | [#(true) 2]
            b: binary #{C3A900} binary/read b 'string                  | "é"
            b: binary #{C3A90062} binary/read b [string-bytes 4]       | ["é"]
            b: binary #{840100000000} binary/read b 'length            | 16777216
            b: binary #{01000100} binary/read b 'fixed16               | 1.0000152587890625
            b: binary #{0102030405} binary/read b [ui8 pad 4 ui8]      | [1 5]
            b: binary/read #{0102} next [ui8 ui16]                     | [258]
            """)
    void keepsWhatWasRead(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("what cannot be read is refused by the name that was written")
    @CsvSource(delimiter = '|', textBlock = """
            b: binary #{0102} binary/read b [ui8 foo]                  | [invalid-spec foo]
            b: binary #{0102} binary/read b 3                          | [out-of-range 3]
            b: binary #{0102} binary/read b -1                         | [out-of-range -1]
            b: binary #{0102} binary/read b 'at                        | [invalid-spec at]
            b: binary #{0102} binary/read b [1]                        | [invalid-spec 1]
            b: binary #{0102} binary/read/into b 1 copy []             | [feature-na _]
            b: binary #{0102} t: protect copy [a b] binary/read/into b [ui8] t | [protected _]
            b: binary #{0102030405} binary/read b [si24le]             | [invalid-spec si24le]
            b: binary #{0102030405} binary/read b [si64]               | [invalid-spec si64]
            b: binary #{0102030405} binary/read b [ui16bebytes]        | [invalid-spec ui16bebytes]
            b: binary #{0102030405} n: 7 binary/read b [at :n]         | [out-of-range :n]
            b: binary #{0102030405} binary/read b [skip 6]             | [out-of-range 6]
            b: binary #{0102030405} binary/read b [bytes 6]            | [out-of-range 6]
            b: binary #{0102030405} binary/read b [bytes ui8]          | [invalid-spec ui8]
            b: binary #{0102030405} binary/read b [ub none]            | [invalid-spec none]
            b: binary #{0102030405} c: 'ui8 binary/read b [:c]         | [invalid-spec :c]
            """)
    void refusesByName(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("the bit to read next is kept as a mask")
    @CsvSource(delimiter = '|', textBlock = """
            b: binary #{0102} binary/read b [bit bit] reduce [b/r-mask index? b/buffer] | [32 1]
            b: binary #{A5C3} reduce [binary/read b 'bit binary/read b 'bit binary/read b 'bit] | [#(true) #(false) #(true)]
            b: binary #{A5C3} binary/read b [ub 3 ui8 ub 2]            | [5 165 0]
            b: binary #{A5C3} binary/read b [ub 8] reduce [b/r-mask index? b/buffer] | [128 2]
            b: binary #{A5} binary/read b [bit bit bit bit bit bit bit bit] reduce [b/r-mask index? b/buffer] | [0 2]
            b: binary #{A5C3} binary/read b [ub 3 align ui8]           | [5 195]
            b: binary #{A5C3} binary/read b [ub 12]                    | [2652]
            b: binary #{A5C3} binary/read b [sb 3 sb 5 sb 8]           | [-3 5 -61]
            b: binary #{A5C3} binary/read b [fb 3 fb 5 fb 8]           | [-0.0000457763671875 0.0000762939453125 -0.0009307861328125]
            b: binary #{A5C3E7F1} binary/read b [ub 31]                | [1390539768]
            b: binary #{A5C3E7F1} binary/read b [sb 31]                | [-756943880]
            b: binary #{A5C3} binary/read b [skipbits 11 ub 5]         | [3]
            b: binary #{A5C3} binary/read b [skipbits 3] binary/read b [ub 5] | [20]
            b: binary #{A5C3} binary/read b [ub 3 at 2 ub 5]           | [5 3]
            b: binary #{A5} binary/read b 'bit binary/init b #{FF} b/r-mask | 64
            b: binary 16 b/r-mask: 64 binary/write b [ui8 255] binary/read b [ub 7] | [127]
            """)
    void keepsTheBitToReadNext(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("bits past the end are refused")
    @CsvSource(delimiter = '|', textBlock = """
            b: binary #{A5} binary/read b [ub 8 ub 1]                  | [out-of-range 1]
            b: binary #{A5} binary/read b [bit bit bit bit bit bit bit bit bit] | [out-of-range bit]
            b: binary #{A5C3} binary/read b [skipbits 24]              | [out-of-range 24]
            b: binary #{A5C3} binary/read b [skipbits -1]              | [out-of-range -1]
            """)
    void refusesBitsPastTheEnd(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
