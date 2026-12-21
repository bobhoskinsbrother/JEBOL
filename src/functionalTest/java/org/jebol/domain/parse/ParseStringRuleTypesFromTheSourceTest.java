package org.jebol.domain.parse;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ParseStringRuleTypesFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String refusalOf(String rules) {
        return answerTo("e: try [parse {abc} " + rules + "] reduce [e/id :e/arg1]");
    }

    @Test
    @DisplayName("a logic, pair, decimal or issue cannot match text and raises parse-rule naming it")
    void refusesValueTextCannotMatch() {
        assertThat(refusalOf("[false]")).isEqualTo("[parse-rule #(false)]");
        assertThat(refusalOf("[1x1]")).isEqualTo("[parse-rule 1x1]");
        assertThat(refusalOf("[{a} 1.5]")).isEqualTo("[parse-rule 1.5]");
        assertThat(refusalOf("[#a]")).isEqualTo("[parse-rule #a]");
    }

    @Test
    @DisplayName("a word holding such a value is refused by its value")
    void refusesWordHoldingValueTextCannotMatch() {
        assertThat(answerTo("""
                r: false e: try [parse {abc} [r]] reduce [e/id :e/arg1]""")).isEqualTo("[parse-rule #(false)]");
    }

    @Test
    @DisplayName("a lit-word is a block rule and refused against text")
    void refusesLitWordAgainstText() {
        assertThat(refusalOf("[{a} 'b {c}]")).isEqualTo("[parse-rule 'b]");
    }

    @Test
    @DisplayName("OPT does not hide a rule that cannot match text")
    void optStillRefuses() {
        assertThat(refusalOf("[opt false {abc}]")).isEqualTo("[parse-rule #(false)]");
    }

    @Test
    @DisplayName("at the end of the input such a rule fails rather than raises, as the C checks the end first")
    void failsQuietlyAtEnd() {
        assertThat(answerTo("""
                parse {} [false]""")).isEqualTo("#(false)");
        assertThat(answerTo("""
                parse {abc} [{abc} false]""")).isEqualTo("#(false)");
    }

    @Test
    @DisplayName("TO and THRU in text refuse a target text cannot hold, naming the keyword")
    void seekRefusesTargetTextCannotHold() {
        assertThat(refusalOf("[thru 1x1]")).isEqualTo("[parse-rule thru]");
        assertThat(refusalOf("[to 1.5]")).isEqualTo("[parse-rule to]");
        assertThat(answerTo("""
                e: try [parse {} [to 1x1]] e/id""")).isEqualTo("parse-rule");
    }

    @Test
    @DisplayName("TO and THRU in text refuse a word holding an operator or a logic")
    void seekRefusesWordHoldingOperatorOrLogic() {
        assertThat(answerTo("""
                e: try [parse {<a>} [thru > <a>]] e/id""")).isEqualTo("parse-rule");
        assertThat(answerTo("""
                e: try [parse {abc} [to < end]] e/id""")).isEqualTo("parse-rule");
        assertThat(answerTo("""
                x: true e: try [parse {abc} [to x]] e/id""")).isEqualTo("parse-rule");
    }

    @Test
    @DisplayName("a word holding an integer is a position for TO and THRU, not text")
    void seekTakesWordHoldingIntegerAsPosition() {
        assertThat(answerTo("""
                n: 2 parse {ab2cd} [to n {b2cd}]""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                n: 2 parse {abc2d} [thru n {c2d}]""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a set-word or get-word spelled as a command raises parse-command naming it")
    void refusesMarkSpelledAsCommand() {
        assertThat(refusalOf("[{a} to: end]")).isEqualTo("[parse-command to:]");
        assertThat(answerTo("""
                e: try [parse [1 hi] [integer! skip: word!]] reduce [e/id :e/arg1]""")).isEqualTo("[parse-command skip:]");
        assertThat(refusalOf("[:skip {ab}]")).isEqualTo("[parse-command :skip]");
        assertThat(answerTo("""
                e: try [parse {ab} [some [end: skip]]] e/id""")).isEqualTo("parse-command");
    }

    @Test
    @DisplayName("a set-word spelled as anything else still marks the position")
    void keepsOrdinaryMark() {
        assertThat(answerTo("""
                parse {ab} [x: {ab}]""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a negative repeat count raises out-of-range naming it, upper bound and word-held counts too")
    void refusesNegativeCount() {
        assertThat(answerTo("""
                e: try [parse {a} [and -1 skip]] reduce [e/id :e/arg1]""")).isEqualTo("[out-of-range -1]");
        assertThat(answerTo("""
                e: try [parse {a} [0 -2 skip]] reduce [e/id :e/arg1]""")).isEqualTo("[out-of-range -2]");
        assertThat(answerTo("""
                n: -3 e: try [parse {a} [n skip]] reduce [e/id :e/arg1]""")).isEqualTo("[out-of-range -3]");
        assertThat(answerTo("""
                e: try [parse [1] [-1 integer!]] reduce [e/id :e/arg1]""")).isEqualTo("[out-of-range -1]");
    }

    @Test
    @DisplayName("a negative count is refused only when the rule is reached")
    void negativeCountOnlyWhenReached() {
        assertThat(answerTo("""
                e: try [parse {a} [{b} | -1 skip | skip]] e/id""")).isEqualTo("out-of-range");
        assertThat(answerTo("""
                parse {a} [skip | -1 skip]""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("the types the C matches against text still match")
    void matchesTypesTextCanHold() {
        assertThat(answerTo("""
                parse {abc} [%abc]""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                parse {a@b} [a@b]""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                parse {abc} [#{616263}]""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                parse {abc} [none {abc}]""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                parse {1} [1 #{31}]""")).isEqualTo("#(true)");
    }
}
