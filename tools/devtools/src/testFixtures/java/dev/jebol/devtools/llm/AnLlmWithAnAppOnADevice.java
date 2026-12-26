package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.devtools.llm.AnLlmsProgram.NEWEST_WITH_HANDSHAKE;

public final class AnLlmWithAnAppOnADevice {

    private static final Message AT_LENGTH = Message.empty().with("wait", 120);
    private static final String WAITING = "is going on, waiting for something to happen.";
    private static final String COUNTING = """
            Rebol [title: "Counting"]
            count: 0
            add-to-count: func [amount [integer!]] [
                count: count + amount
                print ["count is" count]
            ]
            add-to-count 5
            add-to-count 7
            wait none
            """;

    private AnLlmWithAnAppOnADevice() {
    }

    public static void seesUsesAndTestsIt(Path scratch, String platform, String place, String device) throws Exception {
        try (AnAppAnLlmWorksOn app = AnAppAnLlmWorksOn.madeIn(scratch, platform, AnLlmAtTheWindows.NOTES)) {
            app.llm().shakeHands(NEWEST_WITH_HANDSHAKE);
            assertThat(app.llm().use("run_app", AT_LENGTH.with("place", place).with("device", device)))
                    .contains("Run 1 " + WAITING);
            new AnLlmAtTheWindows(app).seesUsesAndTestsThem();
            assertThat(app.llm().use("stop_app")).contains("The app is stopped.");
        }
    }

    public static void changesAndDebugsIt(Path scratch, String platform, String place, String device) throws Exception {
        try (AnAppAnLlmWorksOn app = AnAppAnLlmWorksOn.madeIn(scratch, platform, COUNTING)) {
            AnLlmsProgram llm = app.llm();
            llm.shakeHands(NEWEST_WITH_HANDSHAKE);
            llm.use("set_breakpoint", Message.empty().with("file", "main.reb").with("line", 4)
                    .with("condition", "amount = 7"));

            assertThat(llm.use("run_app", AT_LENGTH.with("place", place).with("device", device)))
                    .contains("Run 1 is stopped at main.reb line 4 by a breakpoint", "count is 5", "amount = 7");
            assertThat(llm.use("evaluate", Message.empty().with("code", "count: 100"))).contains("100");
            assertThat(llm.use("resume", AT_LENGTH.with("how", "on"))).contains("Run 1 " + WAITING, "count is 107");
            assertThat(llm.use("evaluate", Message.empty().with("code", "add-to-count 1").with("in", "app")))
                    .contains("count is 108");
            llm.use("clear_breakpoints");

            app.save("main.reb", COUNTING.replace("add-to-count 7", "add-to-count 8"));
            assertThat(llm.use("check_app", AT_LENGTH))
                    .contains("Run 2 " + WAITING, "count is 5\ncount is 13").doesNotContain("count is 108");

            app.save("main.reb", COUNTING + "]");
            assertThat(llm.use("check_app"))
                    .contains("main.reb does not load:", "waiting for something to happen, with the files from before.");

            app.save("main.reb", COUNTING.replace("count + amount", "count + amuont"));
            assertThat(llm.use("check_app", AT_LENGTH))
                    .contains("Run 3 is stopped at main.reb line 4 by an error", "amuont", "amount = 5");
            assertThat(llm.use("stop_app")).contains("The app is stopped.");
        }
    }
}
