package dev.jebol.application;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
        because = "the phones' tests run with every optional part that can run there, so the product is Bulk")
class TheProductIsNamedAsR3NamesItFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the core alone is Core, a word, as R3's Core product says")
    void isCore() {
        assertThat(answerTo("reduce [system/product type? system/product]")).isEqualTo("[Core #(word!)]");
    }

    @Test
    @DisplayName("VERSION names it in its first line, and VERSION/DATA after Rebol")
    void isInTheVersion() {
        assertThat(answerTo("find/match version {REBOL/Core 3.22.5}")).isNotEqualTo("_");
        assertThat(answerTo("copy/part load version/data 2")).isEqualTo("[Rebol Core]");
    }
}
