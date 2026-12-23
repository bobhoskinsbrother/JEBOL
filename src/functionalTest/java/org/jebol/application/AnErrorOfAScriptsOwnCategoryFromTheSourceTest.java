package org.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnErrorOfAScriptsOwnCategoryFromTheSourceTest {

    private static final String ADD_CATEGORY = """
            put system/catalog/errors 'Mine make object! [
                code: 1000
                type: "Mine-errors"
                message: ["[" :arg1 "]" :arg2]
                plain: "just this"
            ]
            """;

    private final Interpreter interpreter = AnInterpreter.create();

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "make error! [type: 'Mine id: 'message arg1: 1 arg2: {x}] | [1000 Mine message 1 \"x\"]",
            "make error! [type: 'mine id: 'plain] | [1001 mine plain _ _]",
            "try [cause-error 'Mine 'message [2 {y}]] | [1000 Mine message 2 \"y\"]",
    })
    @DisplayName("an error takes its code from the category that a script added to the catalogue")
    void takesCodeFromCatalogue(String making, String fields) {
        assertThat(run(ADD_CATEGORY + String.format("""
                failure: %s
                reduce [failure/code failure/type failure/id failure/arg1 failure/arg2]""", making)))
                .isEqualTo(fields);
    }

    @Test
    @DisplayName("its message is the category's own")
    void saysCategorysMessage() {
        assertThat(run(ADD_CATEGORY + """
                failure: make error! [type: 'Mine id: 'message arg1: 1 arg2: {x}]
                not none? find form failure {** Mine error: [ 1 ] "x"}""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("an object makes one too")
    void isMadeFromObject() {
        assertThat(run(ADD_CATEGORY + """
                failure: make error! make object! [type: 'Mine id: 'plain]
                failure/code""")).isEqualTo("1001");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "[type: 'Mine id: 'nope] | [invalid-arg nope]",
            "[type: 'Nowhere id: 'message] | [invalid-arg Nowhere]",
            "[type: 'Mine] | [invalid-error _]",
    })
    @DisplayName("an id or a category that the catalogue has not is refused")
    void refusesWhatCatalogueHasNot(String spec, String refusal) {
        assertThat(run(ADD_CATEGORY + String.format("""
                failure: try [make error! %s]
                reduce [failure/id failure/arg1]""", spec))).isEqualTo(refusal);
    }

    @Test
    @DisplayName("a category with no code gives an invalid error, and one that is no object is refused")
    void refusesHalfCategory() {
        assertThat(run("""
                put system/catalog/errors 'Codeless make object! [type: {x} message: {m}]
                put system/catalog/errors 'Text {x}
                first-failure: try [make error! [type: 'Codeless id: 'message]]
                second-failure: try [make error! [type: 'Text id: 'message]]
                reduce [first-failure/id second-failure/id]""")).isEqualTo("[invalid-error invalid-arg]");
    }
}
