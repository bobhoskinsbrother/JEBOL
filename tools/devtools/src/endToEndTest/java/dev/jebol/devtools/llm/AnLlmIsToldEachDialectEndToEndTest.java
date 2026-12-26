package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.devtools.llm.AnLlmsProgram.NEWEST_WITH_HANDSHAKE;

@Timeout(300)
class AnLlmIsToldEachDialectEndToEndTest {

    @TempDir
    Path scratch;

    private AnAppAnLlmWorksOn app;
    private AnLlmsProgram llm;

    @BeforeEach
    void connect() throws Exception {
        app = AnAppAnLlmWorksOn.madeIn(scratch, "--desktop", "Rebol [title: {Notes}]");
        llm = app.llm();
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
    }

    @AfterEach
    void disconnect() throws IOException {
        app.close();
    }

    private static Message named(String dialect) {
        return Message.empty().with("name", dialect);
    }

    private String evaluate(String code) {
        return llm.use("evaluate", Message.empty().with("code", code));
    }

    private static List<String> findNames(String... dialects) {
        return Stream.of(dialects).flatMap(dialect -> DialectNotes.read(dialect).commands().stream())
                .flatMap(command -> command.names().stream()).toList();
    }

    @Test
    @DisplayName("a dialect is told whole, or one command of it, with the types the language itself takes")
    void tellsADialect() {
        assertThat(llm.use("dialect", named("draw")))
                .contains("box: pair! pair! decimal!", "corner to corner", "translate: pair!", "from the right");
        assertThat(llm.use("dialect", named("shape"))).contains("hline: decimal!", "lit-word");
        assertThat(llm.use("dialect", named("text"))).contains("underline, u: logic!", "newline, nl: takes nothing");
        assertThat(llm.use("dialect", named("effect"))).contains("feature-na");
        assertThat(llm.use("dialect", named("draw").with("command", "box")))
                .startsWith("box: pair! pair! decimal!").doesNotContain("translate");
        assertThat(llm.failureOf("dialect", named("draw").with("command", "boxes"))).contains("no command boxes");
        assertThat(llm.failureOf("dialect", named("parse"))).contains("draw, shape, text, layout, effect");
    }

    @Test
    @DisplayName("a block is checked against its dialect, and the line where it stops is told")
    void matchesABlock() {
        assertThat(llm.use("match", named("draw").with("code", """
                pen red
                push [
                    box 1x1 20x20
                    bocks 5x5
                ]"""))).startsWith("It stops at line 4: bocks is no command here, and holds no value.")
                .contains("box takes pair! pair! decimal!", "line 3: box 1x1 20x20");
        assertThat(llm.use("match", named("draw").with("code", "box (1x1) 2x2")))
                .startsWith("It stops at line 1: (1x1) is not evaluated here.");
        assertThat(llm.use("match", named("shape").with("code", "move 1x1 12:30 'line 5x5")))
                .contains("Passed over", "12:30 has the type time!", "'line 5x5");
        assertThat(llm.use("match", named("text").with("code", """
                bold "Hello" bold off 14 red "world"
                """))).startsWith("text reads all of it:").contains("14", "255.0.0", "bold #(false)");
        assertThat(llm.failureOf("match", named("draw").with("code", "box ["))).contains("missing");
    }

    @Test
    @DisplayName("the jar gives the pages of its manual, code and all")
    void givesThePagesOfTheManual() {
        assertThat(llm.ask("resources/read", Message.empty().with("uri", "jebol://manual/language/dialects"))
                .parts("contents").getFirst().text("text").orElseThrow())
                .startsWith("# Writing a dialect").contains("```rebol", "delect commands");
    }

    @Test
    @DisplayName("a block is read with the words of the app when that is asked for")
    void matchesWithTheAppsWords() throws Exception {
        app.save("main.reb", """
                Rebol [title: "Notes"]
                corner: 10x10
                print "ready"
                forever [wait 1]
                """);
        llm.use("run_app", Message.empty().with("wait", 60).with("until", "ready"));

        Message asked = named("draw").with("code", "box corner 20x20");
        assertThat(llm.use("match", asked)).startsWith("It stops at line 1: corner is no command here");
        assertThat(llm.use("match", asked.with("in", "app"))).contains("reads all of it", "box 10x10 20x20");
    }

    @Test
    @DisplayName("every command and option the language has is described, and nothing it does not have")
    void describesWhatTheLanguageHas() {
        assertThat(findWords("draw", "block!")).containsExactlyInAnyOrderElementsOf(
                Stream.concat(findNames("draw", "shape").stream().distinct(), Stream.of("type-spec")).toList());
        assertThat(findWords("text", "any-type!")).containsExactlyInAnyOrderElementsOf(
                Stream.concat(findNames("text").stream(), Stream.of("type-spec")).toList());

        String described = Stream.of("draw", "shape").flatMap(dialect -> DialectNotes.read(dialect).commands().stream())
                .map(DialectNotes.Command::description).collect(Collectors.joining(" "));
        assertThat(findWords("draw", "none!")).isNotEmpty().allSatisfy(option ->
                assertThat(described).containsPattern("\\b" + Pattern.quote(option) + "\\b"));
    }

    private List<String> findWords(String dialect, String kind) {
        String words = evaluate("""
                foreach word words-of system/dialects/%s [
                    if find %s type? select system/dialects/%1$s word [print ["word:" word]]
                ]""".formatted(dialect, kind.equals("any-type!") ? kind : "make typeset! [" + kind + "]"));
        return words.lines().filter(line -> line.startsWith("word: ")).map(line -> line.substring(6).strip()).toList();
    }

    @Test
    @DisplayName("every example is read whole by the language as the command it shows")
    void showsExamplesThatWork() {
        for (String dialect : List.of("draw", "shape", "text")) {
            for (DialectNotes.Command command : DialectNotes.read(dialect).commands()) {
                String read = evaluate("""
                        read-back: copy []
                        rest: delect system/dialects/%s [%s] read-back
                        ajoin ["read as " first read-back ", left " length? rest]"""
                        .formatted(dialect.equals("text") ? "text" : "draw", command.example()));

                assertThat(read).as(command.example())
                        .contains("read as " + command.names().getFirst() + ", left 0");
            }
        }
    }
}
