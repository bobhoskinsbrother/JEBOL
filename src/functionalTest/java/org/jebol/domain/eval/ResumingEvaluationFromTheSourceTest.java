package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ResumingEvaluationFromTheSourceTest {

    private String evaluate(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("a call can replace the next word after operator lookahead")
    void readsTheReplacementWord() {
        assertThat(evaluate("""
                price: 5 tax: 17
                revise: func [value] [poke orders 3 'tax value]
                orders: [revise 12 price]
                reduce orders
                """)).isEqualTo("[12 17]");
    }

    @Test
    @DisplayName("a function can turn the next word into an operator while its argument is delivered")
    void checksForAnOperatorAfterTheCall() {
        assertThat(evaluate("""
                operation: 12
                choose: func [base] [operation: :* base]
                do [choose 7 operation 3]
                """)).isEqualTo("21");
    }

    @Test
    @DisplayName("inserting a block into itself copies the original run and keeps positions live")
    void insertsFromTheSameBlock() {
        assertThat(evaluate("""
                columns: [name cost units]
                alias: next columns
                saved: copy columns
                insert alias columns
                remove back tail columns
                reduce [columns alias saved]
                """)).isEqualTo("[[name name cost units cost] [name cost units cost] [name cost units]]");
    }

    @Test
    @DisplayName("a quoted key and a disabled refinement leave the next call's arguments in order")
    void preservesRefinementOrder() {
        assertThat(evaluate("""
                label: func ['key /with value [integer!] /tag text [string!]] [reduce [key value text]]
                with: false
                reduce [label/tag/:with shipping "net" "ignored" label/with postage 4]
                """)).isEqualTo("""
                [[shipping _ "net"] [postage 4 _]]""");
    }

    @Test
    @DisplayName("a rejected nested argument and an early return leave the next receipt intact")
    void startsFreshAfterUnwinding() {
        assertThat(evaluate("""
                discount: func [amount [integer!] /local value] [
                    if negative? amount [return 0]
                    value: amount - 2
                    max 0 value
                ]
                receipt: func [label amount] [rejoin [label "=" amount]]
                result: try [receipt "bad" discount "error"]
                reduce [result/id receipt "book" discount 12 receipt "void" discount -3]
                """)).isEqualTo("""
                [expect-arg "book=10" "void=0"]""");
    }

    @Test
    @DisplayName("returned blocks keep the locals of separate closure calls")
    void preservesEscapingFrames() {
        assertThat(evaluate("""
                make-label: closure [prefix] [[join prefix "-paid"]]
                first-label: make-label "west"
                second-label: make-label "east"
                reduce [do first-label do second-label do first-label]
                """)).isEqualTo("""
                ["west-paid" "east-paid" "west-paid"]""");
    }
}
