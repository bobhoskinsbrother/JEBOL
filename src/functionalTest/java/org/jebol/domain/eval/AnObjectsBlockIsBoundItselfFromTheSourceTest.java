package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnObjectsBlockIsBoundItselfFromTheSourceTest {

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
    @DisplayName("a field a block has not reached yet holds none")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            object [a: b b: 1]                     | #(object! [a: _ b: 1])
            make object! [a: b b: 1]               | #(object! [a: _ b: 1])
            context [a: b b: 1]                    | #(object! [a: _ b: 1])
            make object [c: 1] [a: b b: c]         | #(object! [c: 1 a: _ b: 1])
            o: make object! [a: type? :b b: 1] o/a | #(none!)
            make object! [a: b: c b: 2 c: 3]       | #(object! [a: _ b: 2 c: 3])
            """)
    void holdNoneUntilReached(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("the block given is bound to the object, and its blocks and strings belong to both")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            code: [a: 1 b: [a]] object code get first code            | 1
            code: [a: 1 b: [a]] make object! code get first code      | 1
            code: [a: 1 b: [a]] o: object code same? o/b fourth code  | #(true)
            f: does [object [b: []]] x: f append x/b 1 y: f y/b       | [1]
            f: does [make object! [b: ""]] x: f append x/b 1 y: f y/b | "1"
            """)
    void shareTheBlock(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("OBJECT runs its block from the head, and /ONLY leaves nested blocks alone")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            object skip [a: 1 b: 2] 2                       | #(object! [a: 1 b: 2])
            make object! skip [a: 1 b: 2] 2                 | #(object! [b: 2])
            a: 5 o: object/only [a: 1 b: [a]] get first o/b | 5
            a: 5 o: object [a: 1 b: [a]] get first o/b      | 1
            """)
    void runFromHead(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("BREAK, CONTINUE, RETURN, EXIT and THROW end only OBJECT's block, and leave MAKE OBJECT!")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            object [a: 1 b: return 3 c: 4]              | #(object! [a: 1 b: _ c: _])
            f: does [object [a: 1 exit c: 4] 7] f       | 7
            f: does [make object! [a: 1 exit c: 4] 7] f | #(unset)
            loop 3 [o: object [a: 1 break b: 2]] o      | #(object! [a: 1 b: _])
            loop 3 [o: object [a: 1 continue b: 2]] o   | #(object! [a: 1 b: _])
            catch [object [a: 1 throw 6 b: 2]]          | #(object! [a: 1 b: _])
            catch [make object! [a: 1 throw 6 b: 2]]    | 6
            context [a: 1 break b: 2]                   | #(object! [a: 1 b: _])
            object [a: 1 / 0]                           | [zero-divide _]
            """)
    void endOnlyTheBlock(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("CONSTRUCT binds the words written directly in its block")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            code: [a: 1 b: [a]] construct code get first code             | 1
            a: 5 code: [a: 1 b: [a]] construct code get first fourth code | 5
            a: 5 o: construct [a: 1 b: a] get o/b                         | 1
            o: construct [a: b b: 1] get o/a                              | 1
            """)
    void bindConstructedBlock(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
