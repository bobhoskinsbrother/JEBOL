package org.jebol.application;

import org.jebol.domain.host.ClipboardPort;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class TheClipboardPortFromTheSourceTest {

    private static final class ARememberedClipboard implements ClipboardPort {

        private String held;

        private ARememberedClipboard(String held) {
            this.held = held;
        }

        @Override
        public Optional<String> read() {
            return Optional.of(held);
        }

        @Override
        public boolean write(String text) {
            held = text;
            return true;
        }
    }

    private static String answerTo(String source) {
        return answerWith(new ARememberedClipboard(""), source);
    }

    private static String answerWith(ClipboardPort clipboard, String source) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withClipboard(clipboard),
                message -> { },
                Bounds.standard().grant(HostService.CLIPBOARD));
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String runWithoutTheGrant(String source) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withClipboard(new ARememberedClipboard("secret")),
                OutputPort.discard(),
                Bounds.standard());
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static final class AClipboardEscapedWhileAsking implements ClipboardPort {

        private Interpreter asking;

        @Override
        public Optional<String> read() {
            asking.escape();
            return Optional.empty();
        }

        @Override
        public boolean write(String text) {
            asking.escape();
            return false;
        }
    }

    private static ScriptOutcome escapedWhileAsking(String source) {
        AClipboardEscapedWhileAsking clipboard = new AClipboardEscapedWhileAsking();
        clipboard.asking = Interpreter.createOn(
                AnInterpreter.standardPorts().withClipboard(clipboard),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.CLIPBOARD));
        return clipboard.asking.run(source);
    }

    @Nested
    @DisplayName("an escape while the platform is still answering")
    class EscapedWhileAsking {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"read clipboard://", "write clipboard:// {copied}"})
        @DisplayName("halts the script as soon as the platform returns, not some steps later")
        void halts(String source) {
            assertThat(escapedWhileAsking(source).conclusion()).isEqualTo(Conclusion.HALTED);
        }
    }

    @Nested
    @DisplayName("reading what the operator last copied")
    class Reading {

        @Test
        @DisplayName("answers it as a string")
        void answersAString() {
            assertThat(answerWith(new ARememberedClipboard("hello jebol"),
                    "read clipboard://")).isEqualTo("\"hello jebol\"");
        }

        @Test
        @DisplayName("an empty clipboard is an empty string, not none")
        void readsAnEmptyClipboard() {
            assertThat(answerWith(new ARememberedClipboard(""),
                    "read clipboard://")).isEqualTo("\"\"");
        }

        @Test
        @DisplayName("and reading needs no OPEN around it")
        void readsWithoutOpening() {
            assertThat(answerWith(new ARememberedClipboard("straight in"),
                    "read clipboard://")).isEqualTo("\"straight in\"");
        }

        @Test
        @DisplayName("through a port the caller opened, it reads the same")
        void readsThroughAnOpenedPort() {
            assertThat(answerWith(new ARememberedClipboard("opened first"),
                    "read open clipboard://")).isEqualTo("\"opened first\"");
        }
    }

    @Nested
    @DisplayName("/PART, at its boundaries")
    class ReadingPart {

        @ParameterizedTest(name = "/part {0}")
        @CsvSource({
                "0,   ''",
                "1,   a",
                "4,   abcd",
                "5,   abcde",
                "6,   abcde",
                "-1,  ''",
        })
        void partLimitsTheLength(String asked, String expected) {
            assertThat(answerWith(new ARememberedClipboard("abcde"),
                    "read/part clipboard:// " + asked))
                    .isEqualTo("\"" + expected.replace("''", "") + "\"");
        }
    }

    @Nested
    @DisplayName("/LINES, which answers a block instead of a string")
    class ReadingLines {

        @Test
        @DisplayName("one line for each line the text holds")
        void givesOneEntryPerLine() {
            assertThat(answerWith(new ARememberedClipboard("first\nsecond\nthird"),
                    "read/lines clipboard://"))
                    .isEqualTo("""
                            [
                                "first"
                                "second"
                                "third"
                            ]""");
        }

        @Test
        @DisplayName("text with no line break at all is one line")
        void textWithNoBreak() {
            assertThat(answerWith(new ARememberedClipboard("alone"),
                    "read/lines clipboard://")).isEqualTo("""
                    [
                        "alone"
                    ]""");
        }

        @Test
        @DisplayName("and an empty clipboard has no lines")
        void findsNoLinesInAnEmptyClipboard() {
            assertThat(answerWith(new ARememberedClipboard(""),
                    "read/lines clipboard://")).isEqualTo("[]");
        }
    }

    @Nested
    @DisplayName("writing, which answers the port so writes chain")
    class Writing {

        @Test
        @DisplayName("a string goes on and comes back")
        void roundTripsAString() {
            assertThat(answerTo("""
                    write clipboard:// "put me on"
                    read clipboard://""")).isEqualTo("\"put me on\"");
        }

        @Test
        @DisplayName("an empty string is a write like any other")
        void roundTripsAnEmptyString() {
            assertThat(answerWith(new ARememberedClipboard("was here"), """
                    write clipboard:// ""
                    read clipboard://""")).isEqualTo("\"\"");
        }

        @Test
        @DisplayName("a binary goes on as its bytes read as text")
        void roundTripsABinary() {
            assertThat(answerTo("""
                    write clipboard:// #{4142}
                    read clipboard://""")).isEqualTo("\"AB\"");
        }

        @Test
        @DisplayName("and the answer is the port itself")
        void answersThePort() {
            assertThat(answerTo("""
                    port? write clipboard:// "anything\"""")).isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("what it will not carry")
    class WhatItWillNotCarry {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"5", "0", "-1", "1.5", "[a b]", "none", "true",
                "quote word", "1-Jan-2020", "#\"c\"", "10:30"})
        void refusesAnythingButTextAndBytes(String written) {
            assertThat(answerTo(
                    "failure: try [write clipboard:// " + written + "] failure/id"))
                    .isEqualTo("invalid-port-arg");
        }
    }

    @Nested
    @DisplayName("the port itself, and the verbs its actor has no arm for")
    class ThePortItself {

        @Test
        @DisplayName("a read leaves what it read in the port's data")
        void leavesAReadsAnswerInTheData() {
            assertThat(answerWith(new ARememberedClipboard("left here"), """
                    p: open clipboard://
                    read p
                    reduce [type? p/data p/data]""")).isEqualTo("[#(string!) \"left here\"]");
        }

        @Test
        @DisplayName("and a write leaves none there, because the write is done")
        void leavesNoneAfterAWrite() {
            assertThat(answerTo("""
                    p: open clipboard://
                    write p "gone"
                    type? p/data""")).isEqualTo("#(none!)");
        }

        @Test
        @DisplayName("opening answers an open port and closing shuts it")
        void opensAndCloses() {
            assertThat(answerTo("""
                    p: open clipboard://
                    was: open? p
                    close p
                    reduce [was open? p]""")).isEqualTo("[#(true) #(false)]");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "delete clipboard://",
                "rename clipboard:// %elsewhere",
                "length? open clipboard://",
                "query clipboard:// 'size"})
        void averbItHasNoArmForIsRefusedByName(String written) {
            assertThat(answerTo("failure: try [" + written + "] failure/id"))
                    .isEqualTo("no-port-action");
        }
    }

    @Nested
    @DisplayName("the grant, which is the clipboard's own and not the console's")
    class TheGrant {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "read clipboard://",
                "write clipboard:// \"x\"",
                "open clipboard://"})
        void refusesWithoutIt(String written) {
            assertThat(runWithoutTheGrant("failure: try [" + written + "] failure/id"))
                    .isEqualTo("no-service");
        }

        @Test
        @DisplayName("and nothing of what was on it reaches the script")
        void leaksNothing() {
            assertThat(runWithoutTheGrant("""
                    failure: try [read clipboard://] mold failure"""))
                    .doesNotContain("secret");
        }
    }
}
