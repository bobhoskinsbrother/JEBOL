package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FindFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("searching a binary for a value no binary holds raises not-same-type")
    void refusesNeedleBinaryCannotHold() {
        for (String needle : new String[] {"none", "false", "1x1", "[1]", "'a", "1.0"}) {
            assertThat(answerTo("e: try [find #{000102} " + needle + "] e/id")).isEqualTo("not-same-type");
        }
    }

    @Test
    @DisplayName("SELECT on a binary refuses the same values FIND does")
    void selectRefusesNeedleBinaryCannotHold() {
        assertThat(answerTo("""
                e: try [select #{000102} false] e/id""")).isEqualTo("not-same-type");
    }

    @Test
    @DisplayName("a binary is still searched for bytes, characters, text, bitsets and binaries")
    void searchesBinaryForWhatItCanHold() {
        assertThat(answerTo("""
                #{0102} = find #{000102} 1""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                #{6100} = find #{006100} to char! 97""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                #{6100} = find #{006100} {a}""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                #{6100} = find #{006100} charset {a}""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                #{0102} = find #{000102} #{01}""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a tag searched in a binary is its text with its angle brackets")
    void searchesBinaryForTagWithBrackets() {
        assertThat(answerTo("""
                #{3C613E} = find #{78613C613E} <a>""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                none? find #{786100} <a>""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a bitset searched in a binary is matched against each byte")
    void searchesBinaryForBitsetByByte() {
        assertThat(answerTo("""
                #{0102} = find #{000102} make bitset! #{40}""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                none? find #{0003} make bitset! #{40}""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a byte out of range is still out-of-range, not the wrong type")
    void keepsRangeCheckForIntegers() {
        assertThat(answerTo("""
                e: try [find #{00} 256] e/id""")).isEqualTo("out-of-range");
    }

    @Test
    @DisplayName("a forward search starts where the series is")
    void startsAtThePosition() {
        assertThat(answerTo("(find skip [1 2 1] 1 1) = [1]")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a search from a place that already matches finds that place")
    void countsThePositionItself() {
        assertThat(answerTo("(find find \"abcabc\" \"b\" \"b\") = \"bcabc\""))
                .isEqualTo("#(true)");
    }

    @Test
    @DisplayName("/LAST starts at the end less the needle's width")
    void startsAtTheEndForLast() {
        assertThat(answerTo("(find/last [1 2 1] 1) = [1]")).isEqualTo("#(true)");
        assertThat(answerTo("(find/last [1 2 1 2] [1 2]) = [1 2]")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("/LAST walks back only as far as the position")
    void stopsAtThePositionForLast() {
        assertThat(answerTo("none? find/last skip [1 2 3] 2 1")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("/REVERSE starts one before the position and reaches the head")
    void looksBehindForReverse() {
        assertThat(answerTo("(find/reverse tail [1 2 1] 1) = [1]")).isEqualTo("#(true)");
        assertThat(answerTo("(find/reverse tail \"abc\" \"a\") = \"abc\"")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("/PART bounds the end, counted from the position")
    void boundsTheEndByPart() {
        assertThat(answerTo("none? find/part [1 2 3] 3 2")).isEqualTo("#(true)");
        assertThat(answerTo("(find/part [1 2 3] 3 3) = [3]")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a part of zero finds nothing at all")
    void handlesTheDegeneratePart() {
        assertThat(answerTo("none? find/part [x] 'x 0")).isEqualTo("#(true)");
        assertThat(answerTo("(find/part [x] 'x 1) = [x]")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("/MATCH looks at one place and then stops")
    void looksOnlyHereForMatch() {
        assertThat(answerTo("(find/match [x y] 'x) = [x y]")).isEqualTo("#(true)");
        assertThat(answerTo("none? find/match [y x] 'x")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a word matches another word of any type, unless /CASE or /SAME")
    void matchesAWordAcrossTypes() {
        assertThat(answerTo("(find [a: b] 'a) = [a: b]")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("with /CASE a word must be the same type as well")
    void mindsAWordsTypeWhenAsked() {
        assertThat(answerTo("none? find/case [a: b] 'a")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a block needle matches a run, unless /ONLY")
    void treatsABlockNeedleAsARun() {
        assertThat(answerTo("(find [1 2 3] [2 3]) = [2 3]")).isEqualTo("#(true)");
        assertThat(answerTo("none? find/only [1 2 3] [2 3]"))
                .as("with /ONLY the block is one value to look for")
                .isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a run that would reach past the end does not match")
    void needsRoomForARun() {
        assertThat(answerTo("none? find [1 2] [2 3]")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a datatype needle matches any value of that type")
    void matchesADatatypesValues() {
        assertThat(answerTo("(find [1 \"a\" 2] string!) = [\"a\" 2]")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("with /ONLY a datatype needle looks for the datatype itself")
    void looksForADatatypeAsAValue() {
        assertThat(answerTo("(find/only reduce [1 string!] string!) = reduce [string!]"))
                .isEqualTo("#(true)");
        assertThat(answerTo("none? find/only [1 \"a\"] string!"))
                .as("and it stops asking about the values' types")
                .isEqualTo("#(true)");
        assertThat(answerTo("none? find reduce [1 string!] string!"))
                .as("without /ONLY a datatype needle asks about types, "
                        + "and no value here is a string")
                .isEqualTo("#(true)");
    }

    @Test
    @DisplayName("anything else is compared value against value")
    void findsTheOrdinaryNeedle() {
        assertThat(answerTo("(find [1 2 3] 2) = [2 3]")).isEqualTo("#(true)");
        assertThat(answerTo("none? find [1 2 3] 9")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("/SAME compares by identity rather than by value")
    void usesTheStricterComparisonForSame() {
        assertThat(answerTo("(index? find [1.0 1] 1) = 1")).isEqualTo("#(true)");
        assertThat(answerTo("(index? find/same [1.0 1] 1) = 2")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("FIND answers the series at the match")
    void findAnswersThePlace() {
        assertThat(answerTo("(find [1 2 3] 2) = [2 3]")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("/TAIL answers the series past the match")
    void stepsOverTheNeedleForTail() {
        assertThat(answerTo("(find/tail [1 2 3] 1) = [2 3]")).isEqualTo("#(true)");
        assertThat(answerTo("(find/tail [1 2 3] [1 2]) = [3]")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a match at the very end answers an empty series with /TAIL")
    void handlesTheDegenerateTail() {
        assertThat(answerTo("empty? find/tail [1 2] 2")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("/SAME asks for the very same value, not an equal one")
    void asksIdentityRatherThanEqualityForSame() {
        assertThat(answerTo("""
                one: context [a: 1] two: context [a: 1]
                b: reduce [one two]
                (index? find/same b two) = 2
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a plain FIND takes the first equal value")
    void handlesTheOffPointForSame() {
        assertThat(answerTo("""
                one: context [a: 1] two: context [a: 1]
                b: reduce [one two]
                (index? find b two) = 1
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("/CASE is not /SAME")
    void leavesIdentityAloneForCase() {
        assertThat(answerTo("""
                one: context [a: 1] two: context [a: 1]
                b: reduce [one two]
                (index? find/case b two) = 1
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("/SAME tells two strings apart by which one they are")
    void tellsTwoEqualStringsApartForSame() {
        assertThat(answerTo("""
                s: "a"
                b: reduce ["a" s]
                (index? find/same b s) = 2
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("/SAME on a string minds case, which is what the C says")
    void mindsCaseForSameOnAString() {
        assertThat(answerTo("(find/same \"aAbcdAe\" \"A\") = \"AbcdAe\"")).isEqualTo("#(true)");
    }
}
