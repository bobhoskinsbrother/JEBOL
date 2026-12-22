package org.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class AModuleInAnAbsentOptionalPartFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest
    @ValueSource(strings = {"mysql"})
    @DisplayName("the module table does not offer it, as it offers nothing this build cannot serve")
    void tableDoesNotOfferIt(String name) {
        assertThat(answerTo("find words-of system/modules '" + name)).isEqualTo("_");
    }

    @ParameterizedTest
    @ValueSource(strings = {"mysql"})
    @DisplayName("importing it raises cannot-open, saying the module was not found, and fetches nothing")
    void importIsRefused(String name) {
        assertThat(answerTo("e: try [import '" + name + "] reduce [e/id e/arg1 e/arg2]"))
                .isEqualTo(String.format("""
                        [cannot-open %s "module not found"]""", name));
    }

    @ParameterizedTest
    @CsvSource({"mysql, mysql://me:secret@127.0.0.1/db"})
    @DisplayName("opening its scheme raises no-scheme, as R3's Core product does")
    void schemeIsUnknown(String name, String address) {
        assertThat(answerTo("e: try [open " + address + "] reduce [e/id e/arg1]"))
                .isEqualTo("[no-scheme " + name + "]");
    }
}
