package dev.jebol.domain.eval;

import dev.jebol.application.AnInterpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class DoOfAStringLeavesTheLibraryAloneFromTheSourceTest {

    private static final String TRUE = "#(true)";
    private static final String NAMED_ONLY_IN_THE_STRING = """
            spelt: to word! rejoin ["rem" "ove"]
            library-has-its-own: does [any-function? select lib spelt]
            users: does [get in system/contexts/user spelt]
            """;

    private static String answerTo(String source) {
        return AnInterpreter.displayCase(NAMED_ONLY_IN_THE_STRING + source);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "do {remove: 7}",
            "code: {remove: 7 1} do/next code 'code",
            "do to binary! {Rebol [] remove: 7}",
            "do {do {remove: 7}}",
            "f: func [/local here] [do {here: 1 remove: 7}] f",
    })
    @DisplayName("a library word that a string sets is the user context's, and the library keeps its function")
    void setsTheUsersWord(String doing) {
        assertThat(answerTo(doing + " reduce [library-has-its-own users]")).isEqualTo("[" + TRUE + " 7]");
    }

    @Test
    @DisplayName("a library function that uses a word the string sets works as before")
    void leavesLibraryFunctionsWorking() {
        assertThat(answerTo("do {remove: 7} numbers: [1 2] alter numbers 1 numbers")).isEqualTo("[2]");
    }

    @Test
    @DisplayName("a word the string only names has the library's value in the user context, inside a map too")
    void copiesTheLibrarysValue() {
        assertThat(answerTo("do {o: make object! [remove: 4]} same? users select lib spelt")).isEqualTo(TRUE);
        assertThat(answerTo("do {m: #[remove: 2]} same? users select lib spelt")).isEqualTo(TRUE);
    }

    @Test
    @DisplayName("a function's own words are out of the string's reach")
    void leavesAFunctionsWordsAlone() {
        assertThat(answerTo("f: func [/local here] [here: 1 do {here: 5} here] f")).isEqualTo("1");
    }

    @Test
    @DisplayName("DO/NEXT gives the string's first answer and what is left of it")
    void stepsThroughAString() {
        assertThat(answerTo("code: {remove: 3 remove + 1} reduce [do/next code 'code length? code do code]"))
                .isEqualTo("[3 3 4]");
    }
}
