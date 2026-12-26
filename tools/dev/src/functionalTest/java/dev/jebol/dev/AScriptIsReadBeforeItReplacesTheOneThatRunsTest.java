package dev.jebol.dev;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AScriptIsReadBeforeItReplacesTheOneThatRunsTest {

    private final ScriptCheck check = new ScriptCheck();

    private Optional<String> check(String script) {
        return check.findProblem(script.getBytes(StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Rebol [title: {an app}]\nprint {hello}",
            "print {no header}",
            "#!/usr/bin/env jebol\nRebol []\nprint {it's written after a line of a shell's}",
            "Rebol [type: module name: counting exports: [count]]\ncount: 1",
            "Rebol [needs: [%not-there.reb]]\n1 / 0 quit",
            "",
    })
    @DisplayName("a script that can be read has no problem, whatever it would do when it runs")
    void passesWhatLoads(String script) {
        assertThat(check(script)).isEmpty();
    }

    @Test
    @DisplayName("a script that cannot be read is shown with the error and the line it is on")
    void showsWhatDoesNotLoad() {
        String unfinished = "Rebol []\nprint {fine}\nif true [\n    print {never closed}\n";
        assertThat(check(unfinished).orElseThrow()).contains("Syntax error").contains("missing");

        String misspelt = "Rebol []\nprint {fine}\ntotal: 12x4x\n";
        assertThat(check(misspelt).orElseThrow()).contains("Syntax error").contains("12x4x").contains("line 3");
    }

    @Test
    @DisplayName("one script checked leaves nothing for the next")
    void checksEachAlone() {
        assertThat(check("Rebol [] system/words/print: none")).isEmpty();
        assertThat(check("Rebol [] ]")).isPresent();
        assertThat(check("Rebol [] print 1")).isEmpty();
    }
}
