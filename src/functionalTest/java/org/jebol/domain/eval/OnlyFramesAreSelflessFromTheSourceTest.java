package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class OnlyFramesAreSelflessFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.form(AnInterpreter.create().run(String.format("""
                set/any 'result try [%s]
                either error? :result [
                    mold/all/flat reduce [result/id :result/arg1]
                ] [
                    mold/all/flat :result
                ]""", source)).value());
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("an object, a module, an error and the contexts of the system are not selfless")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            selfless? system                   | #(false)
            selfless? system/contexts/lib      | #(false)
            selfless? system/contexts/user     | #(false)
            selfless? system/contexts/sys      | #(false)
            selfless? object [a: 1]            | #(false)
            selfless? construct [a: 1]         | #(false)
            selfless? in object [a: 1] 'a      | #(false)
            selfless? make error! "x"          | #(false)
            selfless? module [] [a: 1]         | #(false)
            selfless? to word! "never-seen-zz" | [not-defined never-seen-zz]
            """)
    void askAboutObjects(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("the frame of a call, a loop, USE and a closure is selfless")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            f: func [/local a] [selfless? 'a] f | #(true)
            f: closure [a] [selfless? 'a] f 1   | #(true)
            foreach x [1] [selfless? 'x]        | #(true)
            repeat x 1 [selfless? 'x]           | #(true)
            use [x] [selfless? 'x]              | #(true)
            """)
    void askAboutFrames(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
