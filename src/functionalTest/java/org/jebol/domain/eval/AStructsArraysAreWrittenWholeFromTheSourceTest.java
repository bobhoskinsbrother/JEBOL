package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AStructsArraysAreWrittenWholeFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.form(AnInterpreter.create().run("mold/all/flat do [" + source + "]").value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a struct's array takes a vector or a block")
    @CsvSource(delimiter = '|', textBlock = """
            length? make struct! [a0 [int8! [65535]]]                  | 65535
            length? make struct! [a1 [int8! [65536]]]                  | 65536
            length? make struct! [a2 [int8! [70000]]]                  | 70000
            length? make struct! [a3 [int8! [4294967298]]]             | 2
            length? make struct! [a4 [int8! [3 4]]]                    | 3
            s: make struct! [a5 [int8! [0]] b5 [int8!]] s/b5: 7 length? s | 1
            s: make struct! [a6 [int8! [2]]] s/a6: #(int8! [7 8]) s    | #(struct! [a6 [int8! [2]]] [a6: [7 8]])
            s: make struct! [a7 [int8! [2]]] s/a7: next #(int8! [7 8 9]) s | #(struct! [a7 [int8! [2]]] [a7: [8 9]])
            s: make struct! [a8 [int8! [2]]] s/a8: next [7 8 9] s      | #(struct! [a8 [int8! [2]]] [a8: [7 8]])
            s: make struct! [a9 [int8! [1]]] s/a9: [5] s               | #(struct! [a9 [int8! [1]]] [a9: 5])
            s: make struct! [b1 [int8! [1]]] s/b1/1: 6 s               | #(struct! [b1 [int8! [1]]] [b1: 6])
            s: make struct! [b2 [word! [2]]] s/b2: [x y] s             | #(struct! [b2 [word! [2]]] [b2: [x y]])
            s: make struct! [b4 [struct! [x [int8!]] [2]]] s/b4/2/x: 7 s | #(struct! [b4 [struct! [x [int8!]] [2]]] [b4: [#(struct! [x [int8!]] [x: 0]) #(struct! [x [int8!]] [x: 7])]])
            s: make struct! [b6 [struct! [x [int8!]] [2]]] s/b6: [[x: 1] [x: 2]] s | #(struct! [b6 [struct! [x [int8!]] [2]]] [b6: [#(struct! [x [int8!]] [x: 1]) #(struct! [x [int8!]] [x: 2])]])
            make make struct! [b7 [int8! [2]]] [b7: [7 8]]             | #(struct! [b7 [int8! [2]]] [b7: [7 8]])
            make make struct! [b9 [int8!] c1 [int8!]] [7 8]            | #(struct! [b9 [int8!] c1 [int8!]] [b9: 7 c1: 8])
            make make struct! [c2 [int8!]] #{05}                       | #(struct! [c2 [int8!]] [c2: 5])
            s: make struct! [c3 [int8!]] s/c3: 300.7 s/c3              | 44
            s: make struct! [c4 [uint8!]] s/c4: -1.5 s/c4              | 255
            s: make struct! [c5 [struct! [x [int8!]]]] s/c5: [5] s     | #(struct! [c5 [struct! [x [int8!]]]] [c5: #(struct! [x [int8!]] [x: 5])])
            s: make struct! [c6 [rebval!]] s/c6: 1x2 s/c6/x: 5 s/c6    | 5x2
            s: make struct! [c7 [rebval!]] s/c7: 10:00 s/c7/hour: 5 s/c7 | 5:00
            s: make struct! [c8 [rebval!]] s/c8: [1 2] s/c8/1: 5 s/c8  | [5 2]
            s: make struct! [e5 [int8! [2]]] s/e5: #(uint8! [7 200]) s | #(struct! [e5 [int8! [2]]] [e5: [7 -56]])
            make make struct! [f7 [int8!]] #{0506}                     | #(struct! [f7 [int8!]] [f7: 5])
            """)
    void writesArray(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a count, a type or a value that does not fit is refused")
    @CsvSource(delimiter = '|', textBlock = """
            make struct! [d1 [int8! ["x"]]]                            | [invalid-arg [int8! ["x"]]]
            make struct! [d2 [int8! []]]                               | [invalid-arg [int8! []]]
            make struct! [d3 [int8! [1.5]]]                            | [invalid-arg [int8! [1.5]]]
            make struct! [d5 [int64! [500000000]] d6 [int64! [500000000]]] | [size-limit #(unset)]
            make struct! [d7 [struct! foo]]                            | [invalid-arg foo]
            make struct! [d8 [:foo]]                                   | [invalid-arg [:foo]]
            make struct! [d9 []]                                       | [invalid-arg []]
            s: make struct! [e1 [int8! [2]]] s/e1: [5 "a"]             | [invalid-type #(string!)]
            s: make struct! [e2 [int8!]] s/e2: "a"                     | [invalid-type #(string!)]
            s: make struct! [e3 [int8! [1]]] s/e3: 5                   | [bad-path-set s/e3:]
            s: make struct! [e4 [int8! [1]]] s/e4/2: 6                 | [out-of-range 2]
            s: make struct! [e6 [int8! [2]]] s/e6: quote (7 8)         | [bad-path-set s/e6:]
            s: make struct! [e7 [int8!]] s/e7: 5%                      | [invalid-type #(percent!)]
            s: make struct! [e8 [int8!]] s/e8: $5                      | [invalid-type #(money!)]
            s: make struct! [e9 [struct! [x [int8!]] [2]]] s/e9/3: s/e9/1 | [invalid-path s/e9/3:]
            make make struct! [f1 [int8! [2]]] [f1: [7]]               | [invalid-arg [7]]
            make make struct! [f2 [int8! [2]]] [f2: 5]                 | [invalid-arg 5]
            make make struct! [f3 [int8!] f4 [int8!]] [f3: 7 f4:]      | [need-value f4:]
            make make struct! [f5 [int8!]] ["x"]                       | [invalid-type #(string!)]
            make make struct! [f6 [int8!]] 5                           | [invalid-arg 5]
            s: make struct! [b3 [word! [2]]] s/b3: [x y] s/b3/2: 'z s  | [bad-path-set s/b3/2:]
            make make struct! [b8 [int8! [1]]] [b8: [7]]               | [invalid-type #(block!)]
            """)
    void refusesArray(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
