package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnEventIsWrittenWithEveryFieldItHasFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("an event is written with its type, port, gob, offset, key, flags and code")
    @CsvSource(delimiter = '|', textBlock = """
            mold/flat make event! [type: 'up offset: 1x2]              | "make event! [type: 'up offset: 1x2]"
            mold/flat make event! [offset: 1x2]                        | "make event! [ offset: 1x2]"
            mold/flat make event! [type: 'ignore offset: 1x2]          | "make event! [ offset: 1x2]"
            mold/flat make event! [code: 5]                            | "make event! [ code: 5]"
            mold/flat make event! [type: 'control code: 3]             | "make event! [type: 'control key: 'end code: 3]"
            mold/flat make event! []                                   | "make event! []"
            parse mold/flat make event! [type: 'key key: #"a"] [{make event! [type: 'key port: make port! [} thru {] key: #"a" code: 97]} end] | #(true)
            e: make event! [type: 'up offset: 1x2] equal? form e mold e | #(true)
            o: make object! [a: 1] mold/flat make event! [type: 'close port: o] | {make event! [type: 'close port: make object! [a: 1]]}
            g: make gob! [size: 5x5] e: make event! [type: 'down window: g] none? find mold/flat e {gob: make gob! [offset: 0x0 size: 5x5} | #(false)
            e: make event! [type: 'control key: 'left] none? find mold/flat e {make event! [type: 'control port: make port! [} | #(false)
            e: make event! [port: none] none? find mold/flat e {make event! [ port: make port! [} | #(false)
            """)
    void writesFields(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
