package org.jebol.domain.eval;

import org.jebol.application.InterpreterForManyCases;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.assertj.core.api.Assertions.assertThat;

class ComparisonFromTheSourceTest {

    @RegisterExtension
    static final InterpreterForManyCases CASES = new InterpreterForManyCases();

    private static String answerTo(String source) {
        return CASES.display(source);
    }

    private static String readTheErrorIdOf(String source) {
        return answerTo("e: try [" + source + "] either error? e [e/id] ['no-error]");
    }

    private static final String TRUE = "#(true)";
    private static final String FALSE = "#(false)";
    private static final String INVALID_COMPARE = "invalid-compare";
    private static final String NO_ERROR = "no-error";

    @Nested
    @DisplayName("the natives: ten spellings, six questions")
    class WhichNativeAsksWhat {

        @Test
        @DisplayName("each native passes its own strictness, and half of them negate")
        void mapTenNativesOntoSixQuestions() {
            assertThat(answerTo("equal? 1 1.0")).isEqualTo(TRUE);
            assertThat(answerTo("1 = 1.0")).isEqualTo(TRUE);
            assertThat(answerTo("not-equal? 1 1.0")).isEqualTo(FALSE);
            assertThat(answerTo("1 <> 1.0")).isEqualTo(FALSE);
            assertThat(answerTo("1 != 1.0")).isEqualTo(FALSE);

            assertThat(answerTo("equiv? 1 1.0")).isEqualTo(TRUE);
            assertThat(answerTo("not-equiv? 1 1.0")).isEqualTo(FALSE);

            assertThat(answerTo("strict-equal? 1 1.0")).isEqualTo(FALSE);
            assertThat(answerTo("1 == 1.0")).isEqualTo(FALSE);
            assertThat(answerTo("strict-not-equal? 1 1.0")).isEqualTo(TRUE);
            assertThat(answerTo("1 !== 1.0")).isEqualTo(TRUE);

            assertThat(answerTo("same? 1 1.0")).isEqualTo(FALSE);
            assertThat(answerTo("1 =? 1.0")).isEqualTo(FALSE);

            assertThat(answerTo("greater? 2 1")).isEqualTo(TRUE);
            assertThat(answerTo("greater-or-equal? 1 1")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("LESSER? is the greater-or-equal question negated, not a question of its own")
        void treatLesserAsGreaterOrEqualNegated() {
            assertThat(answerTo("lesser? 1 2")).isEqualTo(TRUE);
            assertThat(answerTo("lesser? 1 1")).isEqualTo(FALSE);
            assertThat(answerTo("lesser-or-equal? 1 1")).isEqualTo(TRUE);
            assertThat(answerTo("lesser-or-equal? 2 1")).isEqualTo(FALSE);
            assertThat(answerTo("1 < 2")).isEqualTo(TRUE);
            assertThat(answerTo("1 <= 1")).isEqualTo(TRUE);
        }
    }

    @Nested
    @DisplayName("Compare_Values: the early exit at strictness above one")
    class TheStrictExit {

        @Test
        @DisplayName("== and SAME? answer false for two datatypes rather than coercing")
        void failsStrictEqualityForTwoDatatypes() {
            assertThat(answerTo("97 == 97.0")).isEqualTo(FALSE);
            assertThat(answerTo("97 == 9700%")).isEqualTo(FALSE);
            assertThat(answerTo("97 == #\"a\"")).isEqualTo(FALSE);
            assertThat(answerTo("97 == 0:01:37")).isEqualTo(FALSE);
            assertThat(answerTo("$1 == 1")).isEqualTo(FALSE);
            assertThat(answerTo("97.0 == 9700%")).isEqualTo(FALSE);
            assertThat(answerTo("same? 1 1.0")).isEqualTo(FALSE);
            assertThat(answerTo("same? $1 1")).isEqualTo(FALSE);
        }

        @Test
        @DisplayName("EQUIV? is one below the exit, so it coerces as EQUAL? does")
        void equivCoercesLikeEqual() {
            assertThat(answerTo("equiv? 1 1.0")).isEqualTo(TRUE);
            assertThat(answerTo("equiv? 97 9700%")).isEqualTo(TRUE);
            assertThat(answerTo("equiv? $1 1")).isEqualTo(TRUE);
            assertThat(answerTo("equiv? 0:0:1 1")).isEqualTo(TRUE);
            assertThat(answerTo("equiv? #\"a\" 97")).isEqualTo(TRUE);
        }
    }

    @Nested
    @DisplayName("Compare_Values: the coercion table, one case label at a time")
    class TheCoercionTable {

        @Test
        @DisplayName("an integer meets a decimal, a percent and a money")
        void letsIntegerMeetEveryNumber() {
            assertThat(answerTo("97 = 97.0")).isEqualTo(TRUE);
            assertThat(answerTo("97 = 9700%")).isEqualTo(TRUE);
            assertThat(answerTo("1 = $1")).isEqualTo(TRUE);
            assertThat(answerTo("97 < 97.1")).isEqualTo(TRUE);
            assertThat(answerTo("97 < 9701%")).isEqualTo(TRUE);
            assertThat(answerTo("97 > 96.0")).isEqualTo(TRUE);
            assertThat(answerTo("1 < $2")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("an integer meets a character, comparing against its code point")
        void letsIntegerMeetACharacter() {
            assertThat(answerTo("97 = #\"a\"")).isEqualTo(TRUE);
            assertThat(answerTo("97 < #\"b\"")).isEqualTo(TRUE);
            assertThat(answerTo("98 > #\"a\"")).isEqualTo(TRUE);
            assertThat(answerTo("48 = #\"0\"")).isEqualTo(TRUE);
            assertThat(answerTo("equal? 10000 #\"^(2710)\"")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("an integer meets a time, both becoming seconds")
        void letsIntegerMeetATime() {
            assertThat(answerTo("97 = 0:01:37")).isEqualTo(TRUE);
            assertThat(answerTo("97 < 0:01:38")).isEqualTo(TRUE);
            assertThat(answerTo("98 > 0:01:37")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("an integer meets nothing else, so the case label ends there")
        void keepsIntegerFromEverythingElse() {
            assertThat(answerTo("90 = \"a\"")).isEqualTo(FALSE);
            assertThat(answerTo("90 = 1x1")).isEqualTo(FALSE);
            assertThat(answerTo("90 = 'a")).isEqualTo(FALSE);
            assertThat(answerTo("1 = 1.1.1")).isEqualTo(FALSE);
        }

        @Test
        @DisplayName("a decimal meets an integer, a money and a percent")
        void letsDecimalMeetEveryNumber() {
            assertThat(answerTo("97.0 = 97")).isEqualTo(TRUE);
            assertThat(answerTo("97.0 = 9700%")).isEqualTo(TRUE);
            assertThat(answerTo("1.0 = $1")).isEqualTo(TRUE);
            assertThat(answerTo("97.0 < 98")).isEqualTo(TRUE);
            assertThat(answerTo("97.0 < 9701%")).isEqualTo(TRUE);
            assertThat(answerTo("97.0 > 9600%")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a decimal meets a time, the time becoming seconds")
        void letsDecimalMeetATime() {
            assertThat(answerTo("97.0 = 0:01:37")).isEqualTo(TRUE);
            assertThat(answerTo("97.0 < 0:01:38")).isEqualTo(TRUE);
            assertThat(answerTo("98.0 > 0:01:37")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a percent shares the decimal's case label, so it meets the same set")
        void givesPercentTheDecimalCaseLabel() {
            assertThat(answerTo("9700% = 97")).isEqualTo(TRUE);
            assertThat(answerTo("9700% = 97.0")).isEqualTo(TRUE);
            assertThat(answerTo("100% = $1")).isEqualTo(TRUE);
            assertThat(answerTo("100% = 0:0:1")).isEqualTo(TRUE);
            assertThat(answerTo("100% < 200%")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a decimal does not meet a character, because the label omits it")
        void keepsDecimalFromACharacter() {
            assertThat(answerTo("97.0 = #\"a\"")).isEqualTo(FALSE);
            assertThat(readTheErrorIdOf("97.0 < #\"a\"")).isEqualTo(INVALID_COMPARE);
        }

        @Test
        @DisplayName("a money meets an integer, a decimal and a percent")
        void letsMoneyMeetTheOtherNumbers() {
            assertThat(answerTo("$1 = 1")).isEqualTo(TRUE);
            assertThat(answerTo("$1 = 1.0")).isEqualTo(TRUE);
            assertThat(answerTo("$1 = 100%")).isEqualTo(TRUE);
            assertThat(answerTo("$1 < 2")).isEqualTo(TRUE);
            assertThat(answerTo("$2 > 1.5")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a money does not meet a time, in either direction")
        void keepsMoneyFromATime() {
            assertThat(answerTo("equal? 0:0:1 $1")).isEqualTo(FALSE);
            assertThat(answerTo("equal? $1 0:0:1")).isEqualTo(FALSE);
            assertThat(readTheErrorIdOf("$1 < 0:0:2")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("0:0:1 < $2")).isEqualTo(INVALID_COMPARE);
        }

        @Test
        @DisplayName("any word meets any other word")
        void letsWordsMeetEachOther() {
            assertThat(answerTo("equal? [a] [a:]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? [a] [:a]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? [a] ['a]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? [a] [/a]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? first [a] first [a:]")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("any string meets any other string")
        void stringsMeetEachOther() {
            assertThat(answerTo("equal? \"a\" %a")).isEqualTo(TRUE);
            assertThat(answerTo("equal? \"a\" <a>")).isEqualTo(TRUE);
            assertThat(answerTo("equal? \"a\" to email! \"a\"")).isEqualTo(TRUE);
            assertThat(answerTo("\"a\" < %b")).isEqualTo(TRUE);
            assertThat(answerTo("equal? \"a\" #\"a\"")).isEqualTo(FALSE);
        }

        @Test
        @DisplayName("a character meets an integer and no other number")
        void letsCharacterMeetOnlyAnInteger() {
            assertThat(answerTo("#\"a\" = 97")).isEqualTo(TRUE);
            assertThat(answerTo("#\"a\" = 97.0")).isEqualTo(FALSE);
            assertThat(answerTo("#\"a\" = $97")).isEqualTo(FALSE);
            assertThat(answerTo("#\"a\" = 97%")).isEqualTo(FALSE);
            assertThat(answerTo("#\"a\" <> 97.0")).isEqualTo(TRUE);
            assertThat(answerTo("#\"a\" <> $97")).isEqualTo(TRUE);
            assertThat(answerTo("#\"a\" <> 97%")).isEqualTo(TRUE);
            assertThat(answerTo("#\"a\" <> \"a\"")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a time meets the three non-money numbers")
        void letsTimeMeetTheNonMoneyNumbers() {
            assertThat(answerTo("0:0:1 = 1")).isEqualTo(TRUE);
            assertThat(answerTo("0:0:1 = 1.0")).isEqualTo(TRUE);
            assertThat(answerTo("0:0:1 = 100%")).isEqualTo(TRUE);
            assertThat(answerTo("0:0:1 < 2")).isEqualTo(TRUE);
            assertThat(answerTo("0:0:2 > 1.0")).isEqualTo(TRUE);
            assertThat(answerTo("0:0:1 < 200%")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a datatype with no case label at all falls straight through")
        void uncoercibleTypesAnswerFalse() {
            assertThat(answerTo("1x1 = 1")).isEqualTo(FALSE);
            assertThat(answerTo("equiv? 1x1 1")).isEqualTo(FALSE);
            assertThat(answerTo("[1] = 1")).isEqualTo(FALSE);
            assertThat(answerTo("\"a\" = #\"a\"")).isEqualTo(FALSE);
            assertThat(readTheErrorIdOf("1x1 = 1")).isEqualTo(NO_ERROR);
            assertThat(readTheErrorIdOf("\"a\" <> #\"a\"")).isEqualTo(NO_ERROR);
        }
    }

    @Nested
    @DisplayName("Compare_Values: Trap2(RE_INVALID_COMPARE)")
    class TheRefusal {

        @Test
        @DisplayName("ordering two datatypes that do not coerce raises invalid-compare")
        void raisesOrderingUncoercibleTypes() {
            assertThat(readTheErrorIdOf("#\"a\" < 98.0")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("#\"a\" < $98")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("#\"a\" < 98%")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("#\"a\" < \"a\"")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("#\"a\" < 1x1")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("90 < \"a\"")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("90 < 1x1")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("90.0 < \"a\"")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("90.0 < 1x1")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("0:0:0 < \"a\"")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("0:0:0 < 1x1")).isEqualTo(INVALID_COMPARE);
        }

        @Test
        @DisplayName("all four ordering natives raise, because all four ask the same two questions")
        void raisesForEveryOrderingSpelling() {
            assertThat(readTheErrorIdOf("90 < 1x1")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("90 <= 1x1")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("90 > 1x1")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("90 >= 1x1")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("lesser? 90 1x1")).isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("greater? 90 1x1")).isEqualTo(INVALID_COMPARE);
        }

        @Test
        @DisplayName("the same pairings under the four sameness natives answer instead")
        void answersEveryPairingUnderEqual() {
            assertThat(readTheErrorIdOf("90 = 1x1")).isEqualTo(NO_ERROR);
            assertThat(readTheErrorIdOf("equiv? 90 1x1")).isEqualTo(NO_ERROR);
            assertThat(readTheErrorIdOf("90 == 1x1")).isEqualTo(NO_ERROR);
            assertThat(readTheErrorIdOf("same? 90 1x1")).isEqualTo(NO_ERROR);
        }

        @Test
        @DisplayName("ordering two objects raises, because CT_Object refuses below mode nought")
        void raisesOrderingTwoObjects() {
            assertThat(readTheErrorIdOf("(construct [c: 1]) < construct [c: 2]"))
                    .isEqualTo(INVALID_COMPARE);
            assertThat(readTheErrorIdOf("(construct [c: 1]) > construct [c: 2]"))
                    .isEqualTo(INVALID_COMPARE);
        }
    }

    @Nested
    @DisplayName("CT_Integer, t-integer.c")
    class Integers {

        @Test
        @DisplayName("equality above mode nought, then >= and > below it")
        void integersCompareAsWholeNumbers() {
            assertThat(answerTo("1 = 1")).isEqualTo(TRUE);
            assertThat(answerTo("1 = 2")).isEqualTo(FALSE);
            assertThat(answerTo("1 >= 1")).isEqualTo(TRUE);
            assertThat(answerTo("1 >= 2")).isEqualTo(FALSE);
            assertThat(answerTo("2 >= 1")).isEqualTo(TRUE);
            assertThat(answerTo("1 > 1")).isEqualTo(FALSE);
            assertThat(answerTo("2 > 1")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("the ends of the range compare as signed whole numbers")
        void integersCompareSigned() {
            assertThat(answerTo("equal? 0#FFFFFFFFFFFFFFFF -1")).isEqualTo(TRUE);
            assertThat(answerTo("greater? 0#FFFFFFFFFFFFFFFF -1")).isEqualTo(FALSE);
            assertThat(answerTo("greater? -1 0#FFFFFFFFFFFFFFFE")).isEqualTo(TRUE);
        }
    }

    @Nested
    @DisplayName("CT_Decimal and almost_equal, t-decimal.c")
    class Decimals {

        @Test
        @DisplayName("EQUAL? allows twenty-one steps of the representation and no more")
        void allowTwentyOneSteps() {
            assertThat(answerTo("1.0 = 1.0")).isEqualTo(TRUE);
            assertThat(answerTo("1.0 = 1.0000000000000002")).isEqualTo(TRUE);
            assertThat(answerTo("1.0 = 1.0000000000000044")).isEqualTo(TRUE);
            assertThat(answerTo("1.0 = 1.0000000000000047")).isEqualTo(TRUE);
            assertThat(answerTo("1.0 = 1.0000000000000049")).isEqualTo(FALSE);
        }

        @Test
        @DisplayName("the assertion Rebol's own comment cites beside the twenty-one")
        void holdTheCitedAssertion() {
            assertThat(answerTo("100% %% 3% = 1%")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("EQUIV? allows no steps at all")
        void equivAllowsNoSteps() {
            assertThat(answerTo("equiv? 1.0 1.0")).isEqualTo(TRUE);
            assertThat(answerTo("equiv? 1.0 1.0000000000000002")).isEqualTo(FALSE);
            assertThat(answerTo("equal? 1.0 1.0000000000000002")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("== and SAME? compare the bits")
        void compareTheBitsForStrictEquality() {
            assertThat(answerTo("0.5 == 0.5")).isEqualTo(TRUE);
            assertThat(answerTo("0.5 == 0.5000000000000001")).isEqualTo(FALSE);
            assertThat(answerTo("same? 0.3 (0.1 + 0.1 + 0.1)")).isEqualTo(FALSE);
            assertThat(answerTo("equal? 0.3 (0.1 + 0.1 + 0.1)")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("the four sameness strictnesses give four different answers about NaN")
        void handleNotANumberUnderEachStrictness() {
            assertThat(answerTo("1.#NaN = 1.#NaN")).isEqualTo(TRUE);
            assertThat(answerTo("equiv? 1.#NaN 1.#NaN")).isEqualTo(FALSE);
            assertThat(answerTo("1.#NaN == 1.#NaN")).isEqualTo(FALSE);
            assertThat(answerTo("same? 1.#NaN 1.#NaN")).isEqualTo(TRUE);
            assertThat(answerTo("1.#NaN !== 1.#NaN")).isEqualTo(TRUE);
            assertThat(answerTo("not-equiv? 1.#NaN 1.#NaN")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("ordering below mode nought is plain floating point >= and >")
        void decimalsCompareAsNumbers() {
            assertThat(answerTo("1.0 >= 1.0")).isEqualTo(TRUE);
            assertThat(answerTo("1.0 > 1.0")).isEqualTo(FALSE);
            assertThat(answerTo("1.5 > 1.0")).isEqualTo(TRUE);
        }
    }

    @Nested
    @DisplayName("CT_Char, t-char.c")
    class Characters {

        @Test
        @DisplayName("case folds below mode two and counts at or above it")
        void foldCaseForSamenessOnly() {
            assertThat(answerTo("#\"a\" = #\"A\"")).isEqualTo(TRUE);
            assertThat(answerTo("equiv? #\"a\" #\"A\"")).isEqualTo(TRUE);
            assertThat(answerTo("#\"a\" == #\"A\"")).isEqualTo(FALSE);
            assertThat(answerTo("same? #\"a\" #\"A\"")).isEqualTo(FALSE);
            assertThat(answerTo("#\"a\" == #\"a\"")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("ordering reads the code point and folds nothing")
        void orderByCodePoint() {
            assertThat(answerTo("#\"a\" < #\"b\"")).isEqualTo(TRUE);
            assertThat(answerTo("#\"b\" > #\"a\"")).isEqualTo(TRUE);
            assertThat(answerTo("#\"a\" < #\"B\"")).isEqualTo(FALSE);
        }

        @Test
        @DisplayName("a character against an integer takes the character's path, folding both")
        void foldBothAgainstAnInteger() {
            assertThat(answerTo("#\"a\" = 97")).isEqualTo(TRUE);
            assertThat(answerTo("#\"a\" > 96")).isEqualTo(TRUE);
            assertThat(answerTo("#\"a\" < 98")).isEqualTo(TRUE);
            assertThat(answerTo("97 = #\"a\"")).isEqualTo(TRUE);
            assertThat(answerTo("65 = #\"A\"")).isEqualTo(TRUE);
        }
    }

    @Nested
    @DisplayName("CT_Object and Equal_Object, t-object.c")
    class Objects {

        @Test
        @DisplayName("two objects holding the same number are equal across its datatypes")
        void compareTheirFieldsAsNumbers() {
            assertThat(answerTo("equal? construct [c: 1] construct [c: 1]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? construct [c: 1] construct [c: 1.0]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? construct [c: 1] construct [c: $1]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? construct [c: 1] construct [c: 100%]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? construct [c: 1.0] construct [c: 1]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? construct [c: $1] construct [c: 1]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? construct [c: 100%] construct [c: 1]")).isEqualTo(TRUE);

            assertThat(answerTo("strict-equal? construct [c: 1] construct [c: 1]"))
                    .isEqualTo(TRUE);
            assertThat(answerTo("strict-equal? construct [c: 1] construct [c: 1.0]"))
                    .isEqualTo(FALSE);
            assertThat(answerTo("strict-equal? construct [c: 1] construct [c: $1]"))
                    .isEqualTo(FALSE);
            assertThat(answerTo("strict-equal? construct [c: 1] construct [c: 100%]"))
                    .isEqualTo(FALSE);
        }

        @Test
        @DisplayName("the field names have to agree, and so does how many there are")
        void objectsNeedTheSameFields() {
            assertThat(answerTo("equal? construct [c: 1] construct [d: 1]")).isEqualTo(FALSE);
            assertThat(answerTo("equal? construct [c: 1] construct [c: 1 d: 2]"))
                    .isEqualTo(FALSE);
            assertThat(answerTo("equal? construct [c: 1 d: 2] construct [c: 1]"))
                    .isEqualTo(FALSE);
            assertThat(answerTo("equal? construct [] construct []")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("SAME? asks whether the two are one object, not whether they match")
        void askSameAboutOneObject() {
            assertThat(answerTo("same? construct [c: 1] construct [c: 1]")).isEqualTo(FALSE);
            assertThat(answerTo("o: construct [c: 1] same? o o")).isEqualTo(TRUE);
        }
    }

    @Nested
    @DisplayName("Cmp_Value, f-series.c: the same coercion inside a block")
    class InsideABlock {

        @Test
        @DisplayName("a number in a block coerces across its datatypes")
        void coercesNumbers() {
            assertThat(answerTo("equal? [1] [1.0]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? [1] [100%]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? [1] [$1]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? [$1] [100%]")).isEqualTo(TRUE);
            assertThat(answerTo("equal? [100%] [1.0]")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a string, a character and a time do not coerce inside a block")
        void onlyNumbersAndWordsCoerceInsideABlock() {
            assertThat(answerTo("equal? \"a\" %a")).isEqualTo(TRUE);
            assertThat(answerTo("equal? [\"a\"] [%a]")).isEqualTo(FALSE);

            assertThat(answerTo("equal? 0:0:1 1")).isEqualTo(TRUE);
            assertThat(answerTo("equal? [0:0:1] [1]")).isEqualTo(FALSE);

            assertThat(answerTo("equal? #\"a\" 97")).isEqualTo(TRUE);
            assertThat(answerTo("equal? [#\"a\"] [97]")).isEqualTo(FALSE);

            assertThat(answerTo("equal? [a] [a:]")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("the series functions ask Cmp_Value, so they mind the string datatype")
        void givesTheSeriesFunctionsTheStricterAnswer() {
            assertThat(answerTo("2 == first select [%a [1] \"a\" [2]] \"a\"")).isEqualTo(TRUE);
            assertThat(answerTo("2 == switch \"a\" [%a [1] \"a\" [2]]")).isEqualTo(TRUE);
            assertThat(answerTo("2 == first first find/tail [%a [1] \"a\" [2]] \"a\""))
                    .isEqualTo(TRUE);
            assertThat(answerTo("none? find [\"a\"] %a")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("and stops coercing when asked to mind the case")
        void mindsTheDatatypeForStrictComparison() {
            assertThat(answerTo("strict-equal? [1] [1.0]")).isEqualTo(FALSE);
            assertThat(answerTo("strict-equal? [1] [$1]")).isEqualTo(FALSE);
            assertThat(answerTo("strict-equal? [1] [1]")).isEqualTo(TRUE);
            assertThat(answerTo("strict-equal? [a] [a:]")).isEqualTo(FALSE);
        }
    }

    @Nested
    @DisplayName("Cmp_Value's own decimal allowance, f-series.c")
    class TheAllowanceInsideABlock {

        private static final String ONE = "1.0";
        private static final String ONE_TEN_STEPS_ON = "1.0000000000000022";
        private static final String ONE_ELEVEN_STEPS_ON = "1.0000000000000024";
        private static final String ONE_NINE_STEPS_ON = "1.000000000000002";
        private static final String ONE_TWENTY_ONE_STEPS_ON = "1.0000000000000047";

        @Test
        @DisplayName("EQUAL? allows ten steps inside a block, not the twenty-one")
        void tightensForEqual() {
            assertThat(answerTo("[" + ONE + "] = [" + ONE + "]")).isEqualTo(TRUE);
            assertThat(answerTo("[" + ONE + "] = [" + ONE_NINE_STEPS_ON + "]"))
                    .isEqualTo(TRUE);
            assertThat(answerTo("[" + ONE + "] = [" + ONE_TEN_STEPS_ON + "]"))
                    .isEqualTo(TRUE);
            assertThat(answerTo("[" + ONE + "] = [" + ONE_ELEVEN_STEPS_ON + "]"))
                    .isEqualTo(FALSE);
            assertThat(answerTo("[" + ONE + "] = [" + ONE_TWENTY_ONE_STEPS_ON + "]"))
                    .isEqualTo(FALSE);
        }

        @Test
        @DisplayName("and == allows ten steps inside one, not the none it allows outside")
        void loosensForStrictEqual() {
            assertThat(answerTo("[" + ONE + "] == [" + ONE_TEN_STEPS_ON + "]"))
                    .isEqualTo(TRUE);
            assertThat(answerTo("[" + ONE + "] == [" + ONE_ELEVEN_STEPS_ON + "]"))
                    .isEqualTo(FALSE);

            assertThat(answerTo("equiv? [" + ONE + "] [" + ONE_TEN_STEPS_ON + "]"))
                    .isEqualTo(TRUE);
            assertThat(answerTo("equiv? [" + ONE + "] [" + ONE_ELEVEN_STEPS_ON + "]"))
                    .isEqualTo(FALSE);
        }

        @Test
        @DisplayName("while the same three comparisons outside a block are unchanged")
        void leavesTheTopLevelAllowancesStanding() {
            assertThat(answerTo(ONE + " = " + ONE_TWENTY_ONE_STEPS_ON)).isEqualTo(TRUE);
            assertThat(answerTo(ONE + " = 1.0000000000000049")).isEqualTo(FALSE);
            assertThat(answerTo(ONE + " == 1.0000000000000002")).isEqualTo(FALSE);
            assertThat(answerTo("equiv? " + ONE + " 1.0000000000000002")).isEqualTo(FALSE);
        }

        @Test
        @DisplayName("the ten steps follow the size of the number, sign and all")
        void followsTheNumberInSteps() {
            assertThat(answerTo("[-1.0] = [-1.0000000000000022]")).isEqualTo(TRUE);
            assertThat(answerTo("[-1.0] = [-1.0000000000000024]")).isEqualTo(FALSE);
            assertThat(answerTo("[-1.0] == [-1.0000000000000022]")).isEqualTo(TRUE);

            assertThat(answerTo("[4.56] == [4.5600000000000085]")).isEqualTo(TRUE);
            assertThat(answerTo("[4.56] == [4.560000000000009]")).isEqualTo(FALSE);

            assertThat(answerTo("[0.0] == [5e-323]")).isEqualTo(TRUE);
            assertThat(answerTo("[0.0] == [5.4e-323]")).isEqualTo(FALSE);
        }

        @Test
        @DisplayName("the two zeroes are one number inside a block and two outside")
        void treatsTheTwoZeroesAlike() {
            assertThat(answerTo("[0.0] == [-0.0]")).isEqualTo(TRUE);
            assertThat(answerTo("0.0 == -0.0")).isEqualTo(FALSE);
        }

        @Test
        @DisplayName("a paren, an object field and a map value all reach it")
        void reachesTheSameComparisonFromEveryContainer() {
            assertThat(answerTo("[[1.0]] == [[" + ONE_TEN_STEPS_ON + "]]")).isEqualTo(TRUE);
            assertThat(answerTo("[[1.0]] == [[" + ONE_ELEVEN_STEPS_ON + "]]"))
                    .isEqualTo(FALSE);

            assertThat(answerTo("(to paren! [1.0]) == to paren! [" + ONE_TEN_STEPS_ON + "]"))
                    .isEqualTo(TRUE);

            assertThat(answerTo(
                    "(construct [a: 1.0]) = construct [a: " + ONE_TEN_STEPS_ON + "]"))
                    .isEqualTo(TRUE);
            assertThat(answerTo(
                    "(construct [a: 1.0]) = construct [a: " + ONE_ELEVEN_STEPS_ON + "]"))
                    .isEqualTo(FALSE);
            assertThat(answerTo(
                    "(construct [a: 1.0]) == construct [a: " + ONE_TEN_STEPS_ON + "]"))
                    .isEqualTo(TRUE);

            assertThat(answerTo(
                    "(make map! [a 1.0]) = make map! [a " + ONE_TEN_STEPS_ON + "]"))
                    .isEqualTo(TRUE);
            assertThat(answerTo(
                    "(make map! [a 1.0]) = make map! [a " + ONE_ELEVEN_STEPS_ON + "]"))
                    .isEqualTo(FALSE);
        }

        @Test
        @DisplayName("FIND, SELECT, UNIQUE and SWITCH get the ten steps, not the twenty-one")
        void givesTheSeriesFunctionsTheSameAllowance() {
            assertThat(answerTo("none? find [" + ONE_TEN_STEPS_ON + "] 1.0"))
                    .isEqualTo(FALSE);
            assertThat(answerTo("none? find [" + ONE_ELEVEN_STEPS_ON + "] 1.0"))
                    .isEqualTo(TRUE);
            assertThat(answerTo("none? find [" + ONE_TWENTY_ONE_STEPS_ON + "] 1.0"))
                    .isEqualTo(TRUE);
            assertThat(answerTo("none? find/case [" + ONE_TEN_STEPS_ON + "] 1.0"))
                    .isEqualTo(FALSE);

            assertThat(answerTo("select [" + ONE_TEN_STEPS_ON + " found] 1.0"))
                    .isEqualTo("found");
            assertThat(answerTo("none? select [" + ONE_ELEVEN_STEPS_ON + " found] 1.0"))
                    .isEqualTo(TRUE);

            assertThat(answerTo("length? unique [1.0 " + ONE_TEN_STEPS_ON + "]"))
                    .isEqualTo("1");
            assertThat(answerTo("length? unique [1.0 " + ONE_ELEVEN_STEPS_ON + "]"))
                    .isEqualTo("2");

            assertThat(answerTo("switch 1.0 [" + ONE_TEN_STEPS_ON + " ['yes]]"))
                    .isEqualTo("yes");
            assertThat(answerTo("none? switch 1.0 [" + ONE_ELEVEN_STEPS_ON + " ['yes]]"))
                    .isEqualTo(TRUE);
        }

        @Test
        @DisplayName("two NaNs inside a block are equal however strictly they are asked about")
        void findsTwoNestedNotANumbersEqual() {
            assertThat(answerTo("[1.#NaN] = [1.#NaN]")).isEqualTo(TRUE);
            assertThat(answerTo("equiv? [1.#NaN] [1.#NaN]")).isEqualTo(TRUE);
            assertThat(answerTo("[1.#NaN] == [1.#NaN]")).isEqualTo(TRUE);
            assertThat(answerTo("same? [1.#NaN] [1.#NaN]")).isEqualTo(FALSE);

            assertThat(answerTo("equiv? 1.#NaN 1.#NaN")).isEqualTo(FALSE);
            assertThat(answerTo("1.#NaN == 1.#NaN")).isEqualTo(FALSE);
        }

        @Test
        @DisplayName("ordering a block orders its items by the same allowance")
        void appliesToOrderingToo() {
            assertThat(answerTo("[" + ONE_TEN_STEPS_ON + "] > [1.0]")).isEqualTo(FALSE);
            assertThat(answerTo("[" + ONE_ELEVEN_STEPS_ON + "] > [1.0]")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("and the datatype still counts, ten steps or no")
        void stillCountsTheDatatype() {
            assertThat(answerTo("[1] = [1.0]")).isEqualTo(TRUE);
            assertThat(answerTo("[1] == [1.0]")).isEqualTo(FALSE);
            assertThat(answerTo("[100%] == [" + ONE_TEN_STEPS_ON + "]")).isEqualTo(FALSE);
            assertThat(answerTo("[1.0] == [\"1.0\"]")).isEqualTo(FALSE);
        }
    }
}
