package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CallsWaitingForArgumentsFromTheSourceTest {

    private String evaluate(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("an argument that rewrites the path cannot rename the call in an error")
    void keepsTheNameBeforeTheRefinement() {
        assertThat(evaluate("""
                weigh: func [cargo [integer!] /rate price [integer!]] [cargo]
                book: object [bill: :weigh]
                code: [book/bill/rate 10 (poke first code 2 'renamed "bad")]
                bad: try [do code]
                missing: try [book/bill/rate 10]
                reduce [bad/id bad/arg1 bad/arg2 missing/id missing/arg1 missing/arg2]
                """)).isEqualTo("[expect-arg bill price no-arg bill price]");
    }

    @Test
    @DisplayName("WHERE names the original call after its block changes and NEAR locates the failure")
    void keepsTheOriginalNameInTheBacktrace() {
        assertThat(evaluate("""
                ship: func [parcel] [divide parcel 0]
                manifest: object [send: :ship]
                code: [manifest/send (poke code 1 'renamed 23)]
                e: try [do code]
                reduce [copy/part e/where 2 e/near]
                """)).isEqualTo("[[divide send] [divide parcel 0]]");
    }

    @Test
    @DisplayName("a call started by DO reports the datatype word for a function or action")
    void reportsTheTypeOfTheFunctionDoCalls() {
        assertThat(evaluate("""
                weigh: func [cargo [integer!]] [cargo]
                bad: try [do :weigh "wrong"]
                missing: try [do 'copy]
                reduce [bad/id bad/arg1 bad/arg2 missing/id missing/arg1 missing/arg2]
                """)).isEqualTo("[expect-arg function! cargo no-arg action! value]");
    }

    @Test
    @DisplayName("an alias of DO calls a word, path or function and leaves a block's answer alone")
    void callsOnlyWhatDoReevaluates() {
        assertThat(evaluate("""
                catalogue: object [format: func [title] [uppercase copy title]]
                run: :do
                reduce [run 'copy "label" run 'catalogue/format "ledger" run :catalogue/format "rates"
                    type? run [:catalogue/format] apply :run [:run :catalogue/format "terms"]]
                """)).isEqualTo("""
                ["label" "LEDGER" "RATES" #(function!) "TERMS"]""");
    }

    @Test
    @DisplayName("nested calls, parens and an operator complete before both assignments resume")
    void returnsThroughTheWaitingCalls() {
        assertThat(evaluate("""
                entry: object [amount: none]
                prices: [11 15 18]
                entry/amount: saved: max first prices min (last prices) (second prices) + 1
                words: copy []
                append words 'posted
                reduce [entry/amount saved words]
                """)).isEqualTo("[16 16 [posted]]");
    }
}
