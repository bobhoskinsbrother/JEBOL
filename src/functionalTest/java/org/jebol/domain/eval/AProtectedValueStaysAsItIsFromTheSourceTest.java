package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class AProtectedValueStaysAsItIsFromTheSourceTest {

    private final Interpreter interpreter = AnInterpreter.create();

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private String refusalOf(String source) {
        return answerTo("refused: try [" + source + "] either error? :refused [reduce [refused/id refused/arg1]] ['nothing]");
    }

    @Nested
    @DisplayName("a change of nothing is still a change")
    class NothingToChange {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "append protect {a} {}", "insert protect {a} {}", "clear protect {}", "sort protect []",
                "reverse protect []", "remove/part protect [1] 0", "take protect []", "trim protect {a}",
                "random protect {abc}", "random/only protect [1 2]", "change protect [1] []"})
        @DisplayName("it is refused before anything is looked at")
        void refusesChangeOfNothing(String change) {
            assertThat(refusalOf(change)).isEqualTo("[protected _]");
        }
    }

    @Nested
    @DisplayName("PROTECT/LOCK is for good")
    class LockedForGood {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "s: {ab} protect/lock s unprotect s append s {c}",
                "s: [a 1] protect/lock s unprotect s append s 2",
                "s: #[a 1] protect/lock s unprotect s s/b: 2",
                "s: make bitset! 8 protect/lock s unprotect s append s 1",
                "s: make vector! [1 2] protect/lock s unprotect s s/1: 5",
                "s: make object! [a: 1] protect/lock s unprotect s append s [b 2]"})
        @DisplayName("UNPROTECT does not open the value again")
        void keepsValueProtected(String change) {
            assertThat(refusalOf(change)).isEqualTo("[protected _]");
        }

        @Test
        @DisplayName("a word can be opened again, since the lock is on the value")
        void opensWordAgain() {
            assertThat(answerTo("kept: {ab} protect/lock 'kept unprotect 'kept kept: 5 kept")).isEqualTo("5");
        }

        @Test
        @DisplayName("and so can the fields of an object")
        void opensFieldsAgain() {
            assertThat(answerTo("o: make object! [a: 1] protect/lock o unprotect o o/a: 2 o/a")).isEqualTo("2");
        }
    }

    @Nested
    @DisplayName("what PROTECT reaches")
    class WhatItReaches {

        @Test
        @DisplayName("/VALUES of a block of strings protects the strings and not the block")
        void protectsValuesOfBlock() {
            assertThat(answerTo("""
                    names: [{a} {b}] protect/values names append names 3
                    refused: try [append names/1 {c}] reduce [length? names refused/id]"""))
                    .isEqualTo("[3 protected]");
        }

        @Test
        @DisplayName("an image and a module can be protected, and PROTECTED? tells")
        void protectsImageAndModule() {
            assertThat(answerTo("""
                    img: make image! 2x2 m: module [] [a: 1] v: make vector! [1 2] b: make bitset! 8
                    before: reduce [protected? img protected? m protected? v protected? b]
                    protect img protect m protect v protect b
                    reduce [before reduce [protected? img protected? m protected? v protected? b]]"""))
                    .isEqualTo("""
                            [[#(false) #(false) #(false) #(false)] [#(true) #(true) #(true) #(true)]]""");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "clear img", "append img 1.2.3", "img/1: 1.2.3", "img/rgb: 1.2.3", "img/alpha: 5",
                "truncate next img", "change img 1.2.3", "remove img"})
        @DisplayName("no way of changing a protected image is left open")
        void refusesEveryChangeOfImage(String change) {
            assertThat(refusalOf("img: make image! 2x2 protect img " + change)).startsWith("[protected ");
        }

        @Test
        @DisplayName("a function's own word is not protected")
        void leavesFunctionsOwnWord() {
            assertThat(answerTo("f: func [a] [protect 'a a: 5 a] f 1")).isEqualTo("5");
        }
    }

    @Nested
    @DisplayName("a locked word")
    class ALockedWord {

        @Test
        @DisplayName("is named with its colon when a value is given to it")
        void namesWordRefused() {
            assertThat(refusalOf("kept: 1 protect 'kept kept: 2")).isEqualTo("[locked-word kept:]");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "t: 1.2.3 protect 't t/1: 5", "t: 1x2 protect 't t/x: 5",
                "o: object [t: 1.2.3] protect 'o/t o/t/1: 5",
                "f: func [][t: 1.2.3 protect 't t/1: 5] f"})
        @DisplayName("holding a tuple or a pair refuses a path into it, and TRY catches that")
        void refusesPathIntoTupleOrPair(String change) {
            assertThat(refusalOf(change)).isEqualTo("[locked-word t]");
        }

        @Test
        @DisplayName("may be the word a loop walks with")
        void walksWithLockedWord() {
            assertThat(answerTo("""
                    w: 0 protect 'w seen: copy []
                    foreach w [1 2] [append seen w] repeat w 2 [append seen w] for w 5 6 1 [append seen w]
                    seen""")).isEqualTo("[1 2 1 2 5 6]");
        }

        @Test
        @DisplayName("stops SET over an object before any field is written")
        void writesNoFieldOfObject() {
            assertThat(answerTo("""
                    o: make object! [a: 1 b: 2] protect 'o/b
                    refused: try [set o [5 6]] reduce [refused/id refused/arg1 o/a o/b]"""))
                    .isEqualTo("[locked-word b: 1 2]");
        }

        @Test
        @DisplayName("as a field is hidden to PUT")
        void refusesPut() {
            assertThat(refusalOf("o: make object! [a: 1] protect 'o/a put o 'a 5")).startsWith("[hidden ");
        }
    }

    @Nested
    @DisplayName("a copy of an object")
    class ACopyOfAnObject {

        @Test
        @DisplayName("has the hidden fields its functions use")
        void copiesHiddenFields() {
            assertThat(answerTo("""
                    counter: make object! [count: 1 next-count: does [count: count + 1]]
                    protect/hide 'counter/count
                    copied: copy counter made: make counter [other: 5]
                    reduce [
                        copied/next-count copied/next-count made/next-count counter/next-count
                        words-of copied words-of made]"""))
                    .isEqualTo("[2 3 2 4 [next-count] [next-count other]]");
        }

        @Test
        @DisplayName("keeps the lock of each field, and is itself open")
        void copiesLocks() {
            assertThat(answerTo("""
                    o: make object! [a: 1 b: 2] protect 'o/a copied: copy o
                    refused: try [copied/a: 5] copied/b: 6 append copied [c 3]
                    reduce [refused/id copied/a copied/b copied/c]""")).isEqualTo("[locked-word 1 6 3]");
        }

        @Test
        @DisplayName("is protected apart from the first")
        void protectsCopyApart() {
            assertThat(answerTo("""
                    o: make object! [a: 1] copied: copy o protect 'copied/a o/a: 5
                    refused: try [copied/a: 5] reduce [o/a refused/id]""")).isEqualTo("[5 locked-word]");
        }

        @Test
        @DisplayName("RESOLVE/EXTEND leaves a hidden field as it was")
        void resolvesAroundHiddenField() {
            assertThat(answerTo("""
                    o: make object! [a: 1 tell: does [a]] protect/hide 'o/a
                    resolve/extend o make object! [a: 5 b: 6] reduce [o/tell o/b]""")).isEqualTo("[1 6]");
        }
    }

    @Nested
    @DisplayName("a field that is added")
    class AnAddedField {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "append o [dEf 2]", "insert o [dEf 2]", "resolve/extend o make object! [dEf: 2]",
                "bind/new [dEf] o", "bind/new 'dEf o", "bind/set [dEf: 2] o"})
        @DisplayName("keeps the capitals it was added with")
        void keepsCapitals(String added) {
            assertThat(answerTo("o: make object! [aBc: 1] " + added + " words-of o")).isEqualTo("[aBc dEf]");
        }

        @Test
        @DisplayName("and so do the words of a module")
        void keepsCapitalsOfModule() {
            assertThat(answerTo("mold words-of module [] [aBc: 1]")).contains("aBc");
        }

        @Test
        @DisplayName("BIND/SET adds no word given on its own, and names it as it was given")
        void bindsOnlyWhatIsThere() {
            assertThat(refusalOf("bind/set quote dEf: make object! [a: 1]")).isEqualTo("[not-in-context dEf:]");
        }
    }
}
