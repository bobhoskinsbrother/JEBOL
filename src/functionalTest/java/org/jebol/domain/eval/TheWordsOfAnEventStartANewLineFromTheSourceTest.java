package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class TheWordsOfAnEventStartANewLineFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("an event's type and key are written on a line of their own in a block")
    @CsvSource(delimiter = '|', textBlock = """
            e: make event! [type: 'key key: 'left] mold reduce [e/type] | "[^/    key^/]"
            e: make event! [type: 'key key: 'left] mold reduce [1 e/key] | {[1 #"񐀀"]}
            e: make event! [type: 'key key: #"a"] mold reduce [e/key]  | {[#"a"]}
            e: make event! [type: 'down offset: 1x2] mold reduce [e/type e/offset] | "[^/    down 1x2^/]"
            e: make event! [type: 'down] new-line? reduce [e/type]     | #(true)
            e: make event! [type: 'down] b: append copy [] e/type new-line? b | #(true)
            e: make event! [type: 'down] x: e/type mold reduce [x]     | "[^/    down^/]"
            """)
    void startsLine(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
