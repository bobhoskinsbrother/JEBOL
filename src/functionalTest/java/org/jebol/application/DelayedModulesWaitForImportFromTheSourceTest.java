package org.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class DelayedModulesWaitForImportFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest
    @ValueSource(strings = {"csv", "xml", "wav", "pdf", "ico", "mime-types", "mail", "mysql"})
    @DisplayName("a module whose header asks for delay is stored in system/modules, not evaluated")
    void delayedModuleIsStoredNotEvaluated(String name) {
        assertThat(answerTo("block? system/modules/" + name)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a delayed module's exports are absent until it is imported")
    void exportsWaitForImport() {
        assertThat(answerTo("reduce [value? 'to-csv value? 'mime-type? value? 'send none? in lib 'to-csv]"))
                .isEqualTo("[#(false) #(false) #(false) #(true)]");
        assertThat(answerTo("import 'csv reduce [to-csv [1 2]]")).isEqualTo("""
                ["1,2"]""");
    }

    @Test
    @DisplayName("a delayed codec is not in the catalogue until its module is imported")
    void codecWaitsForImport() {
        assertThat(answerTo("reduce [none? find codecs 'csv none? find codecs 'wav]")).isEqualTo("[#(true) #(true)]");
        assertThat(answerTo("e: try [decode 'csv to binary! {a,b}] reduce [e/id e/arg1]")).isEqualTo("[no-codec csv]");
        assertThat(answerTo("import 'xml true? find codecs 'xml")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("the stored header keeps only what R3's boot writes, so its type is none")
    void storedHeaderIsRebuilt() {
        assertThat(answerTo("spec: first system/modules/csv reduce [spec/name spec/type spec/exports]"))
                .isEqualTo("[csv _ [to-csv load-csv]]");
    }
}
