package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProcessingOrdersFromTheSourceTest {

    private String evaluate(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("unique compares labels from their positions and preserves the first spelling")
    void keepsFirstSpellings() {
        assertThat(evaluate("""
                labels: reduce [next "!Ink" "ink" "INK" "Paper" "paper" "Pen" "pen" "Pencil"]
                reduce [unique labels unique/case labels]
                """)).isEqualTo("""
                [["Ink" "Paper" "Pen" "Pencil"] ["Ink" "ink" "INK" "Paper" "paper" "Pen" "pen" "Pencil"]]""");
    }

    @Test
    @DisplayName("a rejected quantity names its own parameter when the price comes first")
    void reportsTheQuantity() {
        assertThat(evaluate("""
                receipt: func [name [string!] /count amount [integer!] /rate price [decimal!]] [
                    reduce [name amount price]
                ]
                bad: try [receipt/rate/count "pens" 1.5 "two"]
                reduce [bad/id bad/arg2 receipt/rate/count "paper" 3.5 4]
                """)).isEqualTo("""
                [expect-arg amount ["paper" 4 3.5]]""");
    }

    @Test
    @DisplayName("a two-argument COPY/PART leaves the next operation at the right position")
    void takesOneRefinementArgument() {
        assertThat(evaluate("""
                sizes: [S M L XL]
                reduce [copy/part sizes 2 skip sizes 2]
                """)).isEqualTo("[[S M] [L XL]]");
    }

    @Test
    @DisplayName("a disabled batch consumes both arguments and leaves the next order intact")
    void consumesDisabledArguments() {
        assertThat(evaluate("""
                send: func ['label /batch id [integer!] pieces [integer!] /note text [string!]] [
                    reduce [label id pieces text]
                ]
                batch: false
                reduce [send/note/:batch tape "cancel" "bad" none send/note/batch pen "rush" 8 3 send card]
                """)).isEqualTo("""
                [[tape _ _ "cancel"] [pen 8 3 "rush"] [card _ _ _]]""");
    }

    @Test
    @DisplayName("parse retries a prefix, accepts a final empty alternative and skips just one after THEN")
    void triesAlternativesInOrder() {
        assertThat(evaluate("""
                rule: ["ship" "ped" | "ship" | "collect"]
                reduce [
                    parse "ship" rule
                    parse "collect" rule
                    parse "" ["ship" |]
                    parse "hold" [["ship" | "hold"] end]
                    parse "ship" ["s" then "z" | "ship" | "ship"]
                ]
                """)).isEqualTo("[#(true) #(true) #(true) #(true) #(true)]");
    }
}
