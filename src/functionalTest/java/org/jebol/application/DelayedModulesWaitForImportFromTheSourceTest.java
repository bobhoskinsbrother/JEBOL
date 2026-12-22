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
    @ValueSource(strings = {"mime-types", "mime-field", "quoted-printable", "braille", "mail"})
    @DisplayName("a module whose header asks for delay is stored in system/modules, not evaluated")
    void delayedModuleIsStoredNotEvaluated(String name) {
        assertThat(answerTo("block? system/modules/" + name)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a delayed module's exports are absent until it is imported")
    void exportsWaitForImport() {
        assertThat(answerTo("reduce [value? 'mime-type? value? 'send none? in lib 'mime-type?]"))
                .isEqualTo("[#(false) #(false) #(true)]");
        assertThat(answerTo("import 'mime-types {text/html} = mime-type? %a.html")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a delayed codec is not in the catalogue until its module is imported")
    void codecWaitsForImport() {
        assertThat(answerTo("reduce [none? find codecs 'braille none? find codecs 'quoted-printable]"))
                .isEqualTo("[#(true) #(true)]");
        assertThat(answerTo("e: try [decode 'quoted-printable to binary! {a}] reduce [e/id e/arg1]"))
                .isEqualTo("[no-codec quoted-printable]");
        assertThat(answerTo("import 'quoted-printable true? find codecs 'quoted-printable")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("the stored header keeps only what R3's boot writes, so its type is none")
    void storedHeaderIsRebuilt() {
        assertThat(answerTo("spec: first system/modules/mime-types reduce [spec/name spec/type spec/exports]"))
                .isEqualTo("[mime-types _ [mime-type?]]");
    }
}
