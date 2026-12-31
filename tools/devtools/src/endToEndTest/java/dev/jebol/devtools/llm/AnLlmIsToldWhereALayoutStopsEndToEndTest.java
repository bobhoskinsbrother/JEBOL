package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.devtools.llm.AnLlmsProgram.NEWEST_WITH_HANDSHAKE;

@Tag("opens-a-real-window")
@Timeout(300)
class AnLlmIsToldWhereALayoutStopsEndToEndTest {

    private static final Message LAYOUT = Message.empty().with("name", "layout");

    @TempDir
    Path scratch;

    private AnAppAnLlmWorksOn app;
    private AnLlmsProgram llm;

    @BeforeEach
    void connect() throws Exception {
        app = AnAppAnLlmWorksOn.madeIn(scratch, "--desktop", """
                Rebol [title: "Notes"]
                show-notes: func [] [
                    view [
                        title "Notes"
                        group 2 [
                            label "Name"
                            button 12:30 "Go"
                        ]
                    ]
                ]
                show-notes
                """);
        llm = app.llm();
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
    }

    @AfterEach
    void disconnect() throws IOException {
        app.close();
    }

    @Test
    @DisplayName("an app whose layout cannot be read stops at VIEW, and the line in the layout is told")
    void stopsAtTheLayout() {
        assertThat(llm.use("run_app", Message.empty().with("wait", 60)))
                .contains("Cannot parse the GUI dialect at: 12:30", "main.reb line 3", "(main.reb line 7)");
        assertThat(llm.use("look", Message.empty())).contains("show-notes");
    }

    @Test
    @DisplayName("a layout is described with every style and action the GUI has, in the GUI's own words")
    void describesALayout() {
        assertThat(llm.use("dialect", LAYOUT)).contains("options: block!", "field: pair! string!/block! tuple!",
                "Single action button with text.", "alert: string! none!/string!", "Popup an alert message.");
        assertThat(llm.use("dialect", LAYOUT.with("command", "button"))).startsWith("The style button: ");
        assertThat(llm.use("dialect", LAYOUT.with("command", "look"))).contains("r3-2010");
        assertThat(llm.failureOf("dialect", LAYOUT.with("command", "buttn"))).contains("no style or action buttn");
    }

    @Test
    @DisplayName("a layout is checked without being shown, panels inside it and all, and each example reads whole")
    void matchesALayout() {
        assertThat(llm.use("match", LAYOUT.with("code", """
                title "Notes"
                panel 2 [
                    label "Name"
                    buttn "Go"
                ]"""))).startsWith("It stops at line 4: buttn is no command here, and holds no value.")
                .contains("The GUI halts there.", "line 3: label");
        assertThat(DialectNotes.read("layout").commands()).allSatisfy(command -> assertThat(
                llm.use("match", LAYOUT.with("code", """
                        text "a" %s field""".formatted(command.example())))).startsWith("layout reads all of it"));
        assertThat(llm.use("match", LAYOUT.with("code", "look 1990 text {a}")))
                .startsWith("It stops at line 1: look needs one of material material-dark material-auto r3-2010.");
        assertThat(llm.use("match", LAYOUT.with("code", """
                title "Hello" name: field button "Greet" do [alert get-face name]""")))
                .contains("line 1: do [alert get-face name]");
    }
}
