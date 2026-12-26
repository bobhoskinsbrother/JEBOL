package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.devtools.llm.AnLlmsProgram.NEWEST_WITH_HANDSHAKE;

@Tag("opens-a-real-window")
@Timeout(300)
class AnLlmUsesAnAppsWindowsEndToEndTest {

    @TempDir
    Path scratch;

    @Test
    @DisplayName("an LLM sees the app's window, clicks and types in it, does so again after a save, and runs the app's tests in it")
    void usesTheWindowsOfAnAppHere() throws Exception {
        try (AnAppAnLlmWorksOn app = AnAppAnLlmWorksOn.madeIn(scratch, "--desktop", AnLlmAtTheWindows.NOTES)) {
            app.llm().shakeHands(NEWEST_WITH_HANDSHAKE);
            assertThat(app.llm().use("run_app", Message.empty().with("wait", 60)))
                    .contains("Run 1 is going on, waiting for something to happen.");
            new AnLlmAtTheWindows(app).seesUsesAndTestsThem();
        }
    }
}
