package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class WhatAVectorIsMadeOfAndTellsFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a short binary fills the first bytes, an empty vector answers none for any name, and several fields asked at once are counted as decimals")
    @CsvSource(delimiter = '|', textBlock = """
            make vector! [int32! 2 #{0102}]                            | #(int32! [513 0])
            make vector! [int32! 2 #{010203040506}]                    | #(int32! [67305985 1541])
            make vector! [int32! 2 #{01020304050607080910}]            | #(int32! [67305985 134678021])
            make vector! [int16! 2 #{01}]                              | #(int16! [1 0])
            make vector! [uint64! 1 #{01}]                             | #(uint64! [1])
            make vector! [float! 2 #{0102}]                            | #(float32! [7.1886611219863116e-43 0.0])
            make vector! [int32! #{0102}]                              | #(int32! [])
            make vector! [int32! #{0102030405}]                        | #(int32! [67305985])
            make vector! [int32! 1 #{01020304} 2]                      | #(int32! [67305985] 2)
            v: make vector! [int8! []] v/foo                           | _
            v: make vector! [int8! []] query v 'foo                    | _
            v: make vector! [int8! []] query v 'deviation              | _
            v: make vector! [int8! []] q: query v [length foo] reduce [q/length q/foo length? q] | [0 _ 4]
            v: make vector! [uint64! [-1 0 1]] q: query v [min max] reduce [q/min q/max] | [-1 1]
            v: make vector! [uint64! [-1 0 1]] q: query v [minimum: :range] reduce [q/minimum last q] | [-1 2]
            v: make vector! [uint64! [-1 0 1]] query v 'min            | 0
            v: make vector! [uint64! [-1 0 1]] v/max                   | -1
            v: make vector! [int64! [9007199254740993 1]] q: query v [max sum range] reduce [q/max q/sum q/range] | [9007199254740992 9007199254740992 9007199254740991]
            v: make vector! [int64! [9007199254740993 1]] query v 'max | 9007199254740993
            v: make vector! [int8! [3 -4]] o: query v object! reduce [o/minimum o/maximum o/sum o/range] | [-4 3 -1 7]
            v: make vector! [uint64! [-1 0 1]] o: query v object! reduce [o/minimum o/maximum o/sum o/range] | [-1 1 0 2]
            v: make vector! [float! [1.5 -2.5]] q: query v [min max range] reduce [q/min q/max q/range] | [-2.5 1.5 4.0]
            """)
    void makesAndAnswers(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a vector is not made from a vector, and a filled one refuses a name it does not know")
    @CsvSource(delimiter = '|', textBlock = """
            v: make vector! [int8! [3 1 2]] to vector! v               | [bad-make-arg #(vector!)]
            v: make vector! [int8! []] to vector! v                    | [bad-make-arg #(vector!)]
            v: make vector! [int8! [3 1 2]] make vector! v             | [bad-make-arg #(vector!)]
            v: make vector! [int8! [3 1 2]] v/foo                      | [invalid-path v/foo]
            v: make vector! [int8! [3 1 2]] query v 'foo               | [cannot-use foo]
            """)
    void refuses(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
