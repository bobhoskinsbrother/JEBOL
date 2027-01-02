package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public record AnLlmAtTheWindows(AnAppAnLlmWorksOn app) {

    public static final String NOTES = """
            Rebol [title: "Notes"]
            notes: copy []
            keep-note: func [text [string!]] [
                append notes text
                print ["kept" text]
            ]
            view/options [
                label "Name"
                entry: field "Ann"
                add: button "Add note" do [keep-note get-face entry]
                button "Delete" do [if request/ask "Notes" "Really delete them?" [clear notes print "deleted"]]
                loud: check "Loud"
                kinds: text-list ["one" "two" "three"]
            ] [title: "Notes"]
            """;
    private static final int LINE_THAT_KEEPS = 4;
    private static final int LEAST_COLOURS_OF_A_WINDOW = 10;
    private static final int LEAST_SIDE_OF_A_WINDOW = 100;
    private static final Message NOTHING = Message.empty();
    private static final Message AT_LENGTH = NOTHING.with("wait", 60);
    private static final Message NO_PICTURE = NOTHING.with("picture", "no");

    public void seesUsesAndTestsThem() throws IOException {
        seesThem();
        usesThem();
        isToldWhatCannotBeDone();
        stopsInWhatAButtonDoes();
        repeatsItsStepsAfterASave();
        testsTheApp();
        judgesATestByTheErrorsInItsOwnCode();
        blamesTheTestTheAppStoppedIn();
        findsTheAppWhereATestStoppedIt();
    }

    private AnLlmsProgram llm() {
        return app.llm();
    }

    private static Message steps(String steps) {
        return AT_LENGTH.with("steps", steps);
    }

    private static void assertTells(String answer, String linesToFind) {
        assertThat(answer).contains(linesToFind.lines().toList());
    }

    private void seesThem() throws IOException {
        List<Message> content = llm().ask("tools/call", NOTHING.with("name", "see_app").with("arguments", NOTHING))
                .parts("content");

        assertThat(content).hasSize(2);
        assertTells(content.getFirst().text("text").orElseThrow(), """
                Window 1, "Notes"
                label "Name"
                field entry "Ann"
                button add "Add note"
                check loud "Loud", off
                text-list kinds of ["one" "two" "three"]
                """);
        assertThat(content.getLast().text("type")).contains("image");
        assertThat(content.getLast().text("mimeType")).contains("image/png");
        assertThat(countColours(content.getLast().text("data").orElseThrow())).isGreaterThan(LEAST_COLOURS_OF_A_WINDOW);
        assertTells(llm().use("see_app", NO_PICTURE), """
                button add "Add note"
                """);
    }

    private static long countColours(String picture) throws IOException {
        BufferedImage painted = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(picture)));
        assertThat(Math.min(painted.getWidth(), painted.getHeight())).isGreaterThan(LEAST_SIDE_OF_A_WINDOW);
        return Arrays.stream(painted.getRGB(0, 0, painted.getWidth(), painted.getHeight(), null, 0, painted.getWidth()))
                .distinct().count();
    }

    private void usesThem() {
        assertTells(llm().use("use_app", steps("""
                fill entry "Bob Lee"
                click add
                click loud
                click "two"
                expect [notes = ["Bob Lee"]]
                """)), """
                Done in
                kept Bob Lee
                Run 1 is going on
                field entry "Bob Lee"
                check loud "Loud", on
                with "two" chosen
                """);
        assertThat(llm().use("use_app", steps("""
                click "Delete"
                click "Yes"
                expect [empty? notes]
                """))).contains("deleted");
        assertThat(llm().use("check_app", AT_LENGTH)).contains("Nothing was printed.");
    }

    private void isToldWhatCannotBeDone() {
        String ended = llm().failureOf("use_app", steps("""
                click add
                click "Nowhere"
                click "Delete"
                """));
        assertTells(ended, """
                The steps ended at line 2: click "Nowhere"
                there is no "Nowhere" in a window
                kept Bob Lee
                Window 1,
                """);
        assertThat(ended).doesNotContain("Window 2,");
        assertTells(llm().failureOf("use_app", steps("expect/within [notes = []] 0.2")), """
                expected [notes = []]
                after 0.2 seconds
                """);
        assertThat(llm().failureOf("use_app", steps("click ["))).contains("missing");
    }

    private void stopsInWhatAButtonDoes() {
        llm().use("set_breakpoint", NOTHING.with("file", "main.reb").with("line", LINE_THAT_KEEPS));

        assertTells(llm().use("use_app", steps("""
                fill entry "Cat"
                click add
                click "Delete"
                click "Yes"
                """)), """
                The app stopped before the steps were done
                Run 1 is stopped at main.reb line 4
                text = "Cat"
                """);
        assertTells(llm().use("see_app", NO_PICTURE), """
                field entry "Cat"
                """);
        llm().use("clear_breakpoints");
        assertTells(llm().use("resume", AT_LENGTH.with("how", "on").with("until", "deleted")), """
                kept Cat
                deleted
                """);
    }

    private void repeatsItsStepsAfterASave() throws IOException {
        llm().use("use_app", steps("""
                fill entry "Dee"
                click add
                """));
        assertThat(llm().failureOf("use_app", AT_LENGTH)).contains("were done in this run already");
        app.save("main.reb", NOTES.replace("kept", "noted"));

        assertTells(llm().use("use_app", AT_LENGTH), """
                Done in
                Run 2 is going on
                noted Bob Lee
                deleted
                noted Dee
                field entry "Dee"
                check loud "Loud", on
                """);
    }

    private void testsTheApp() throws IOException {
        app.save("tests/first.reb", """
                Rebol [title: "What the app keeps"]
                test "a note is kept" [
                    fill entry "Eve"
                    click "Add note"
                    expect [notes = ["Eve"]]
                ]
                test "the notes go on from the test before" [
                    expect [notes = ["Eve"]]
                ]
                """);
        app.save("tests/second.reb", """
                Rebol []
                test "nothing is kept at first" [
                    expect [empty? notes]
                ]
                test "a button that is not there" [
                    click "Save note"
                ]
                """);
        Path tests = app.folder().resolve("tests");
        FileTime secondSaved = Files.getLastModifiedTime(tests.resolve("second.reb"));
        Files.setLastModifiedTime(tests.resolve("first.reb"), FileTime.from(secondSaved.toInstant().minusSeconds(1)));

        assertTells(llm().use("test_app", AT_LENGTH), """
                3 passed, 1 failed
                FAILED tests/second.reb "a button that is not there"
                line 6: click "Save note"
                there is no "Save note" in a window of the app
                button add "Add note"
                passed tests/first.reb "a note is kept"
                passed tests/second.reb "nothing is kept at first"
                after tests/second.reb was saved
                """);

        app.save("main.reb", NOTES.replace("Add note", "Save note"));
        app.save("tests/first.reb", """
                Rebol []
                test "a note is kept" [click "Save note" expect [notes = ["Ann"]]]
                """);
        String again = llm().use("test_app", AT_LENGTH);
        assertThat(again).contains("3 passed, 0 failed");
        assertThat(again.indexOf("passed tests/second.reb")).isLessThan(again.indexOf("passed tests/first.reb"));
        assertThat(llm().use("test_app", AT_LENGTH.with("file", "first"))).contains("1 passed, 0 failed");
        assertThat(llm().use("test_app", AT_LENGTH.with("name", "a note is kept"))).contains("1 passed, 0 failed");
        assertThat(llm().failureOf("test_app", AT_LENGTH.with("name", "no such test"))).contains("no such test");
    }

    private static String halvingApp() {
        return NOTES.replace("view/options [", """
                half: func [n [integer!]] [
                    if odd? n [cause-error 'user 'message ["odd"]]
                    n / 2
                ]
                view/options [
                    button "Halve" do [half 3]""");
    }

    private void judgesATestByTheErrorsInItsOwnCode() throws IOException {
        app.save("main.reb", halvingApp());
        app.save("tests/caught.reb", """
                test "one before" [expect [2 = half 4]]
                test "caught by try" [expect [error? try [half 3]]]
                test "caught in a step" [refused: try [half 3]  expect [error? refused]]
                test "caught by attempt" [expect [none? attempt [half 3]]]
                test "caught by nothing in a step" [half 3]
                test "caught by nothing in a condition" [expect/within [half 3] 0.1]
                test "one after" [expect [3 = half 6]]
                """);

        assertTells(llm().use("test_app", AT_LENGTH.with("file", "caught")), """
                5 passed, 2 failed
                FAILED tests/caught.reb "caught by nothing in a step"
                line 5: test "caught by nothing in a step" [half 3]
                odd
                FAILED tests/caught.reb "caught by nothing in a condition"
                expected [half 3], which failed: odd
                passed tests/caught.reb "one after"
                """);
    }

    private void blamesTheTestTheAppStoppedIn() throws IOException {
        app.save("tests/blamed.reb", """
                test "one before" [expect [2 = half 4]]
                test "stops the app" [click "Halve"]
                test "one after" [expect [3 = half 6]]
                """);

        assertTells(llm().use("test_app", AT_LENGTH.with("file", "blamed")), """
                1 passed, 1 failed
                FAILED tests/blamed.reb "stops the app"
                The app stopped in the middle of it
                passed tests/blamed.reb "one before"
                not run: tests/blamed.reb "one after"
                """);
    }

    private void findsTheAppWhereATestStoppedIt() throws IOException {
        app.save("main.reb", NOTES.replace("Add note", "Save note").replace("append notes text", "append notes txet"));

        assertTells(llm().use("test_app", AT_LENGTH.with("file", "first")), """
                0 passed, 1 failed
                The app stopped in the middle of it
                is stopped at main.reb line 4 by an error
                txet
                The app is left where it stopped
                """);
        assertThat(llm().use("look", NOTHING.with("value", "text"))).contains("Ann");
    }
}
