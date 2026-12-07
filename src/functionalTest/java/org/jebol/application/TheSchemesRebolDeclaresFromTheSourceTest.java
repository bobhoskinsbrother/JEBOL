package org.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class TheSchemesRebolDeclaresFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static final String THE_BUILDS_OWN_SCHEME = "bundled";

    static List<String> listTheSchemesTheLibraryDeclares() {
        List<String> declared = new ArrayList<>();
        boolean inside = false;
        for (String line : readTheBorrowedPortFile().split("\n")) {
            if (line.startsWith("init-schemes:")) {
                inside = true;
            }
            if (inside && line.startsWith("\t\tname: '")) {
                declared.add(line.substring("\t\tname: '".length()).trim());
            }
        }
        return declared;
    }

    static List<String> listBuildsOwnSchemes() {
        List<String> declared = new ArrayList<>();
        Matcher named = Pattern.compile("sys/make-scheme \\[.*? name: '([a-z-]+)").matcher(readResource("/org/jebol/boot/schemes.reb"));
        while (named.find()) {
            declared.add(named.group(1));
        }
        return declared;
    }

    private static String readTheBorrowedPortFile() {
        return readTheBorrowedFile("sys-ports.reb");
    }

    private static String readTheBorrowedFile(String name) {
        return readResource("/org/jebol/mezz/" + name);
    }

    private static String readResource(String path) {
        try (InputStream open = TheSchemesRebolDeclaresFromTheSourceTest.class.getResourceAsStream(path)) {
            return new String(open.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    @Nested
    @DisplayName("the names, which are Rebol's declaration and not a list kept here")
    class TheNames {

        @Test
        @DisplayName("the library declares thirteen, and the four that were missing are among them")
        void countThirteenInTheLibrary() {
            assertThat(listTheSchemesTheLibraryDeclares())
                    .hasSize(13)
                    .contains("callback", "clipboard", "serial", "udp");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("org.jebol.application."
                + "TheSchemesRebolDeclaresFromTheSourceTest#listTheSchemesTheLibraryDeclares")
        void includeEverySchemeTheLibraryDeclares(String scheme) {
            assertThat(answerTo("object? get in system/schemes (quote "
                    + scheme + ")")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("and BUNDLED beside them, which is this build's own")
        void stillIncludeTheBundledScheme() {
            assertThat(answerTo("object? get in system/schemes (quote "
                    + THE_BUILDS_OWN_SCHEME + ")")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("the build's own boot file declares BUNDLED, NOTIFICATION, LOCATION and CAMERA")
        void declareTheBuildsOwn() {
            assertThat(listBuildsOwnSchemes()).containsExactly(THE_BUILDS_OWN_SCHEME, "notification", "location",
                    "camera");
        }

        @Test
        @DisplayName("nothing is registered that Rebol does not declare, bar the protocols and the build's own")
        void inventNothingBesideBundled() {
            List<String> allowed = new ArrayList<>(listTheSchemesTheLibraryDeclares());
            allowed.addAll(listTheSchemesTheOptionalSysFilesDeclare());
            allowed.addAll(listBuildsOwnSchemes());
            String registered = answerTo("mold sort copy words-of system/schemes");
            for (String name : registered
                    .replaceAll("[\\[\\]\"{}]", "").trim().split("\\s+")) {
                assertThat(name).satisfiesAnyOf(
                        each -> assertThat(allowed).contains(each),
                        each -> assertThat(listTheProtocolsTheLibraryBrings()).contains(each));
            }
        }

        @Test
        @DisplayName("the optional MIDI file declares midi, and it is registered")
        void takeMidiFromTheMidiFile() {
            assertThat(listTheSchemesTheOptionalSysFilesDeclare()).containsExactly("midi");
            assertThat(answerTo("object? get in system/schemes (quote midi)")).isEqualTo("#(true)");
        }

        private List<String> listTheSchemesTheOptionalSysFilesDeclare() {
            List<String> declared = new ArrayList<>();
            for (String line : readTheBorrowedFile("sys-ports-midi.reb").split("\n")) {
                if (line.startsWith("\tname: '")) {
                    declared.add(line.substring("\tname: '".length()).trim());
                }
            }
            return declared;
        }

        private static List<String> listTheProtocolsTheLibraryBrings() {
            return List.of("http", "https", "tls", "smtp", "smtps", "pop3", "pop3s",
                    "mysql", "rdap", "whois", "daytime", "mail", "safe");
        }
    }

    @Nested
    @DisplayName("the standard ports the declaration opens")
    class TheStandardPorts {

        @Test
        @DisplayName("input is open, and it is the same port as output")
        void shareOnePortForInputAndOutput() {
            assertThat(answerTo("""
                    reduce [
                        port? system/ports/input
                        port? system/ports/output
                        same? system/ports/input system/ports/output
                    ]""")).isEqualTo("[#(true) #(true) #(true)]");
        }

        @Test
        @DisplayName("and the callback port is open too")
        void keepTheCallbackPortOpen() {
            assertThat(answerTo("port? system/ports/callback")).isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("what opening one answers")
    class WhatOpeningAnswers {

        @Test
        @DisplayName("the callback scheme answers a port, which is what a real 3.22.5 answers")
        void answersAPortForTheCallbackScheme() {
            assertThat(answerTo("port? open callback://")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("the serial scheme opens to nothing, which is what a real 3.22.5 answers")
        void answersNothingForTheSerialScheme() {
            assertThat(answerTo("""
                    none? try [open serial://usb/9600]""")).isEqualTo("#(true)");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"udp://:40999", "clipboard://"})
        void refusesASchemeWithADeviceForWantOfItsGrant(String url) {
            assertThat(answerTo("failure: try [open " + url + "] failure/id"))
                    .isEqualTo("no-service");
        }

        @Test
        @DisplayName("and a name nobody declares is still refused as no scheme at all")
        void stillRefusesAnUnknownScheme() {
            assertThat(answerTo("""
                    failure: try [open frobozz://] failure/id"""))
                    .isEqualTo("no-scheme");
        }
    }

    @Nested
    @DisplayName("every spelling of a specification reaches the same registered scheme")
    class EverySpelling {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "open udp://:40999",
                "open UDP://:40999",
                "open [scheme: 'udp]",
                "open quote udp"})
        void reachesTheScheme(String written) {
            assertThat(answerTo("failure: try [" + written + "] failure/id"))
                    .isEqualTo("no-service");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"make port! quote udp", "make port! [scheme: 'udp]"})
        void answersAPortWhenMadeIntoOne(String written) {
            assertThat(answerTo("port? " + written)).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a specification naming no scheme at all is still no scheme")
        void namesNoSchemeForAnEmptySpecification() {
            assertThat(answerTo("failure: try [open []] failure/id"))
                    .isEqualTo("no-scheme");
        }
    }

    @Nested
    @DisplayName("none of them is a device, and asking one to do anything says so")
    class NoneOfThemIsADevice {

        @Test
        @DisplayName("the callback port opens and then serves no reading, naming the verb")
        void leavesTheCallbackPortServingNothing() {
            assertThat(answerTo("""
                    failure: try [read open callback://]
                    reduce [failure/id failure/arg1]"""))
                    .isEqualTo("[no-port-action read:]");
        }

        @Test
        @DisplayName("and DO-CALLBACK, which drives it, answers none for an event carrying no callback")
        void doCallbackOfAnOrdinaryEvent() {
            assertThat(answerTo("""
                    do-callback make event! []""")).isEqualTo("_");
        }

        @Test
        @DisplayName("reading the clipboard is refused, not answered with an empty one")
        void refusesReadingTheClipboard() {
            assertThat(answerTo("""
                    failure: try [read clipboard://] failure/id"""))
                    .isEqualTo("no-service");
        }
    }
}
