package dev.jebol.domain.eval;

import dev.jebol.application.AnInterpreter;
import dev.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ABlockPastItsHeadKeepsItsLinesFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.form(AnInterpreter.create().run(source).value()).replace('\n', '~');
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a block, paren or hash written with its position keeps its line breaks")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            mold/all next load {[^/a b^/c]}                | #(block! [~    a b~    c~] 2)
            mold/all next load {[a^/b c]}                  | #(block! [a~b c] 2)
            mold/all tail load {[^/a [^/b] c]}             | #(block! [~    a [~        b~    ] c~] 4)
            mold/all next first load {[(^/a b^/c)]}        | #(paren! [~    a b~    c~] 2)
            mold/all reduce [next load {[^/a b]}]          | [#(block! [~    a b~] 2)]
            mold/all make object! [a: next load {[^/1 2]}] | #(object! [~    a: #(block! [~        1 2~    ] 2)~])
            mold/all/flat next load {[^/a b^/c]}           | #(block! [a b c] 2)
            mold next load {[a^/b c]}                      | [~    b c~]
            mold/all next load {[a b]}                     | #(block! [a b] 2)
            mold/all make hash! load {[a^/b c]}            | #(hash! [a~b c])
            mold/all next make hash! load {[a^/b c]}       | #(hash! [~    b c~] 2)
            mold/all make hash! load {[^/a b]}             | #(hash! [~    a b~])
            """)
    void writesTheLinesOfAPositionedBlock(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a path that would not read back as one is written whole, with its position")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            mold next to path! [1 a b]          | a/b
            mold/all next to path! [1 a b]      | #(path! [1 a b] 2)
            mold tail to path! [1 a b]          | ``
            mold next to path! [a 1 b]          | #(path! [a 1 b] 2)
            mold/all next to path! [a b c]      | #(path! [a b c] 2)
            mold next to set-path! [1 a b]      | a/b:
            mold next to lit-path! [1 [a] b]    | #(lit-path! [1 [a] b] 2)
            form next to path! [a 1 b]          | #(path! [a 1 b] 2)
            mold reduce [next to path! [a 1 b]] | [#(path! [a 1 b] 2)]
            """)
    void writesAWholePathWithItsPosition(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a path made from a block has none of its line breaks, and the block keeps them")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            mold to block! to path! load {[a^/b c]}     | [a b c]
            mold to block! make path! load {[^/a b^/c]} | [a b c]
            mold to block! to set-path! load {[a^/b c]} | [a b c]
            mold to block! to get-path! load {[a^/b c]} | [a b c]
            mold to block! to lit-path! load {[a^/b c]} | [a b c]
            mold to paren! load {[a^/b c]}              | (a~b c)
            mold to block! to path! load {[a b^/]}      | [a b]
            b: load {[a^/b c]} to path! b mold b        | [a~b c]
            mold to block! to path! load {[a [^/b] c]}  | [a [~    b~] c]
            """)
    void dropsTheLinesOfABlockMadeAPath(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
