package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnImageMadeFromAnImageFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("MAKE with none or an empty block, MAKE and TO copy what stands from the image's position")
    @CsvSource(delimiter = '|', textBlock = """
            i: make image! [2x2 #{010203040506070809101112}] make i none | #(image! 2x2 #{010203040506070809101112})
            i: make image! [2x2 #{010203040506070809101112}] make i [] | #(image! 2x2 #{010203040506070809101112})
            i: make image! [2x2 #{010203040506070809101112}] make i 1x1 | #(image! 1x1 #{FFFFFF})
            i: next make image! [2x2 #{010203040506070809101112} #{FF80007F}] make i none | #(image! 2x1 #{040506070809} #{8000})
            i: next make image! [2x2 #{010203040506070809101112} #{FF80007F}] to image! i | #(image! 2x1 #{040506070809} #{8000})
            i: next make image! [2x2 #{010203040506070809101112} #{FF80007F}] make image! i | #(image! 2x1 #{040506070809} #{8000})
            i: next make image! [3x2 #{010203040506070809101112131415161718}] to image! i | #(image! 3x1 #{040506070809101112})
            i: make image! [2x2 #{010203040506070809101112}] j: to image! i j/1: 9.9.9 i | #(image! 2x2 #{010203040506070809101112})
            i: make image! [2x2 #{010203040506070809101112}] j: make i none j/1: 9.9.9 i | #(image! 2x2 #{010203040506070809101112})
            i: tail make image! [2x2 #{010203040506070809101112}] to image! i | #(image! 0x0 #{})
            """)
    void copies(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("the datatype alone takes neither")
    @CsvSource(delimiter = '|', textBlock = """
            make image! none                                           | [malconstruct _]
            make image! []                                             | [malconstruct []]
            make image! [5]                                            | [malconstruct [5]]
            """)
    void refuses(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
