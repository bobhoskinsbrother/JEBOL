package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnEventKeepsWhatItWasGivenFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a key and an offset share one place in an event")
    @CsvSource(delimiter = '|', textBlock = """
            e: make event! [type: 'move offset: 3x4 key: 'up] reduce [to word! e/type e/offset e/key e/code] | [move 0x6 _ _]
            e: make event! [key: 'up offset: 3x4] reduce [to word! e/type e/offset e/key e/code] | [key 3x4 #"񀀃" _]
            e: make event! [key: #"a" offset: 3x4] reduce [to word! e/type e/offset e/key e/code] | [key 3x4 #"񀀃" _]
            e: make event! [offset: 3x4 key: #"a"] reduce [to word! e/type e/offset e/key e/code] | [key _ #"a" 97]
            e: make event! [key: #"a"] e/key: 'down reduce [to word! e/type e/key e/code] | [key #"򀀀" 524288]
            e: make event! [type: 'control key: 'down] reduce [to word! e/type e/key e/code] | [control _ _]
            e: make event! [type: 'control code: 5] reduce [to word! e/type to word! e/key e/code] | [control left 5]
            e: make event! [type: 'control code: 500] reduce [to word! e/type e/key e/code] | [control _ 500]
            e: make event! [type: 'key code: -1] reduce [to word! e/type e/code] | [key 4294967295]
            e: make event! [type: 'key code: 5000000000] e/code        | 705032704
            """)
    void keepsFields(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("events and structs have no order")
    @CsvSource(delimiter = '|', textBlock = """
            greater? make event! [] make event! []                     | [invalid-compare #(event!)]
            (make event! [type: 'up]) <= make event! [type: 'up]       | [invalid-compare #(event!)]
            min make event! [] make event! []                          | [expect-arg min]
            s: make struct! [a [int8!]] s < s                          | [invalid-compare #(struct!)]
            greater-or-equal? make struct! [a [int8!]] make struct! [a [int8!]] | [invalid-compare #(struct!)]
            """)
    void refusesOrder(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
