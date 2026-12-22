package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
        because = "it asks what the core holds alone, and the Android app carries the view part beside it")
class TheCoreHoldsNoViewFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "view", "unview", "load-gui", "size-class?", "handle-events", "do-events", "init-view-system",
            "show", "cursor", "gui-metric", "init-top-window", "show-soft-keyboard", "zoom-window",
            "size-text", "caret-to-offset", "offset-to-caret", "material-scheme", "request-color"})
    @DisplayName("the core has no value for a word only the view part brings")
    void hasNoWordOfViews(String word) {
        assertThat(answerTo("none? attempt [get/any in lib '" + word + "]")).isEqualTo("#(true)");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"map-event", "map-gob-offset", "request-file", "request-dir", "request-password", "browse"})
    @DisplayName("what R3's Core product has of windows stays in the core")
    void keepsWhatCoreHas(String word) {
        assertThat(answerTo("native? get in lib '" + word)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("the font and para templates are none, and system/view keeps its three fields")
    void templatesAreNone() {
        assertThat(answerTo("mold reduce [system/standard/font system/standard/para words-of system/view]"))
                .contains("_ _ [screen-gob handler metrics");
    }
}
