package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OperatorWithNothingOnLeftLosesLastFrameWordFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the operator takes none for its left and the function's last argument ends unset")
    void lastArgumentEndsUnset() {
        assertThat(answerTo("f: func [a b] [reduce [:a unset? get/any 'b]] f = 1 2"))
                .isEqualTo("[#(false) #(true)]");
        assertThat(answerTo("f: func [a b] [reduce [:a unset? get/any 'b]] f = none 7"))
                .isEqualTo("[#(true) #(true)]");
        assertThat(answerTo("f: func [a b c] [reduce [:a :b unset? get/any 'c]] f = 1 2 3"))
                .isEqualTo("[#(false) 2 #(true)]");
        assertThat(answerTo("f: func [a] [:a] f = 1")).isEqualTo("#(false)");
    }

    @Test
    @DisplayName("every argument is still read, so what follows the call is evaluated after it")
    void argumentsAreStillRead() {
        assertThat(answerTo("f: func [a b] [:a] f = 1 2 3")).isEqualTo("3");
        assertThat(answerTo("f: func [a b] [:a] reduce [f = 1 2 99]")).isEqualTo("[#(false) 99]");
        assertThat(answerTo("f: func [a b] [:a] e: try [f = 1] reduce [e/id e/arg2]")).isEqualTo("[no-arg b]");
    }

    @Test
    @DisplayName("the word lost is the frame's last, whether a local, a refinement or a refinement's argument")
    void lostWordIsFramesLast() {
        assertThat(answerTo("f: func [a b /local x] [reduce [:a :b value? 'x]] f = 1 2"))
                .isEqualTo("[#(false) 2 #(false)]");
        assertThat(answerTo("f: func [a b /r c] [reduce [:a :b r unset? get/any 'c]] f = 1 2"))
                .isEqualTo("[#(false) 2 _ #(true)]");
        assertThat(answerTo("f: func [a b /r] [reduce [:a :b r]] e: try [f/r = 1 2] reduce [e/id e/arg1]"))
                .isEqualTo("[no-value r]");
    }

    @Test
    @DisplayName("it is the innermost call that loses its word, through a path or a quoted argument too")
    void innermostCallLosesIt() {
        assertThat(answerTo("f: func [a b] [reduce [:a unset? get/any 'b]] g: func [p] [p] g f = 1 2"))
                .isEqualTo("[#(false) #(true)]");
        assertThat(answerTo("f: func [a b] [reduce [:a unset? get/any 'b]] o: object [m: :f] o/m = 1 2"))
                .isEqualTo("[#(false) #(true)]");
    }

    @Test
    @DisplayName("the argument the operator filled keeps the operator's result, even when it is the last")
    void filledArgumentKeepsResult() {
        assertThat(answerTo("f: func ['a b] [:b] f x = 1")).isEqualTo("#(false)");
        assertThat(answerTo("f: func [a] [a] f <> 0")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a closure keeps all its arguments")
    void closureKeepsItsArguments() {
        assertThat(answerTo("f: closure [a b] [reduce [:a :b]] f = 1 2")).isEqualTo("[#(false) 2]");
    }
}
