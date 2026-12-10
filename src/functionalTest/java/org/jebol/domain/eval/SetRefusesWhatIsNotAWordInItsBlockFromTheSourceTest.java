package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SetRefusesWhatIsNotAWordInItsBlockFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("a none in the block is invalid-arg naming it, the words before it set and the words after it not")
    void none() {
        assertThat(answerTo("""
                e: try [set [a _ b] [1 2 3]]
                reduce [e/id e/arg1 a value? 'b]""")).isEqualTo("[invalid-arg _ 1 #(false)]");
    }

    @Test
    @DisplayName("so is a number, a string and a block, each named")
    void otherValues() {
        assertThat(answerTo("""
                reduce [
                    (e: try [set [a 3] [1 2]] reduce [e/id e/arg1])
                    (e: try [set [c "c"] [1 2]] reduce [e/id e/arg1])
                    (e: try [set [d [x]] [1 2]] reduce [e/id e/arg1])
                ]""")).isEqualTo("""
                [[invalid-arg 3] [invalid-arg "c"] [invalid-arg [x]]]""");
    }

    @Test
    @DisplayName("an issue is refused where it stands too, after the word before it is set")
    void issue() {
        assertThat(answerTo("""
                e: try [set [a #x] [1 2]]
                reduce [e/id e/arg1 a]""")).isEqualTo("[invalid-arg #x 1]");
    }

    @Test
    @DisplayName("/some passes over a value that is not a word where the value it would take is none")
    void someSkipsIt() {
        assertThat(answerTo("""
                set/some [a _ b] [1 #(none) 3]
                reduce [a b]""")).isEqualTo("[1 3]");
    }

    @Test
    @DisplayName("a get-word takes the value of the word it is given, and a set-word and a lit-word the value itself")
    void getWord() {
        assertThat(answerTo("""
                b: 5
                set [:a c: 'd] [b b b]
                reduce [a c d]""")).isEqualTo("[5 b b]");
    }
}
