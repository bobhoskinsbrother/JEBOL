package dev.jebol.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheServicesMessagesAreMatchedAndNeverDoneTest {

    private static final String YES = "#(true)";
    private static final String NO = "#(false)";

    @TempDir
    Path scratch;

    private TheDevtoolsApp app;

    @BeforeEach
    void loadTheMessages() {
        app = TheDevtoolsApp.copiedInto(scratch).load("messages.reb");
        app.answerTo("""
                was-done: no
                judge: func [text] [messages/judge-request messages/read-message text]
                """);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[1 folders %/home/ada/]",
            "[2 new %/home/ada/my-notes/]",
            "[2 new %/home/ada/my-notes/ title {My notes} id {org.ada.notes} for [mac web]]",
            "[3 open %/C/Users/Ada/My%20notes/]",
            "[4 close]",
            "[5 forget %/home/ada/old/]",
            "[6 read %lib/store.reb]",
            "[7 edit %main.reb 12]",
            "[8 set editor {code -g}]",
            "[8 set java %/usr/lib/jvm/java-25/]",
            "[9 end]",
            "[10 run]",
            "[10 run in window]",
            "[10 run in android device {Pixel 7} errors every until {ready} wait 60]",
            "[10 run in page port 8080]",
            "[11 check]",
            "[11 check until {saved} wait 10]",
            "[12 stop]",
            "[13 break %main.reb 12]",
            "[13 break %main.reb 12 if {1 < length? notes}]",
            "[13 break %main.reb 12 print {there are {length? notes}}]",
            "[14 clear]",
            "[14 clear %main.reb]",
            "[14 clear %main.reb 12]",
            "[15 errors none]",
            "[16 pause]",
            "[17 resume]",
            "[17 resume until {done} wait 5]",
            "[17 step into]",
            "[17 step over wait 5]",
            "[17 step out]",
            "[17 restart]",
            "[18 calls]",
            "[19 values 1]",
            "[20 inside 14]",
            "[20 inside {customer/address} call 2]",
            "[21 change 14 {text} {{Buy bread}}]",
            "[22 evaluate {1 + 1}]",
            "[22 evaluate {notes} in app call 2 wait 10]",
            "[23 script %found.reb give [read clock] folder %data/ wait 5]",
            "[23 script {print now}]",
            "[24 help {append}]",
            "[25 dialect draw {box}]",
            "[26 match layout {button {Add}} in session]",
            "[27 see]",
            "[27 see window 1 picture]",
            "[28 use {click {Add}} wait 30]",
            "[28 use]",
            "[29 test]",
            "[29 test file %tests/notes.reb name {a note is added} in browser wait 120]",
            "[30 stop-tests]",
            "[31 package for [linux web] service]",
            "[32 release for [android]]",
            "[33 stop-package]",
            "[34 allow on [run debug test]]",
            "[34 allow off]"})
    @DisplayName("each request is taken as it is written")
    void eachRequestIsTaken(String request) {
        assertThat(app.answerTo("word? judge {%s}".formatted(request))).isEqualTo(YES);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "folders [1 done [[%apps/] [%notes/ app {My notes}]]]",
            "new [1 done %/home/ada/my-notes/]",
            "open [1 done]",
            "read [1 done {Rebol [title: {Notes}]}]",
            "run [1 done state [running in window] printed {} problems []]",
            "check [1 done state [stopped %main.reb 12 by breakpoint] printed {Saved^/} problems [] saved 3]",
            "check [1 done state [stopped by error {main.reb cannot be loaded}] printed {} problems [[{missing ]} %main.reb 14]]]",
            "check [1 done state [waiting in page at http://127.0.0.1:8080/4f/] printed {} problems []]",
            "resume [1 done state [ended {The app ended by itself}] printed {} problems []]",
            "step [1 done state [stopped %main.reb 13 by step] printed {} problems []]",
            "restart [1 done state [running in window] printed {} problems []]",
            "break [1 done stands 13]",
            "break [1 done kept 12]",
            "calls [1 done [[1 {save-note} %main.reb 12] [2 {on-click} %main.reb 30]]]",
            "values [1 done [[{Local} [[{text} {{Buy milk}}] [{notes} {[...]} 14]]]]]",
            "inside [1 done {[{Buy milk}]} [[{1} {{Buy milk}}]]]",
            "change [1 done {{Buy bread}}]",
            "evaluate [1 done {[1 2]} type block! inside 15 printed {}]",
            "script [1 done ended {it ended by itself} printed {} wanted [{read %/etc/}]]",
            "help [1 done {APPEND takes...}]",
            "see [1 done windows [[1 {My notes} size 400x300 front [[button name add says {Add} at 10x10 size 80x24]]]] picture #{89504E47}]",
            "test [1 done passed 7 failed 1 left-out 0]",
            "package [1 done [linux %build/jebol/linux/notes.deb web %build/jebol/web/]]",
            "allow [1 done]",
            "package [1 failed {Android's SDK is not here}]"})
    @DisplayName("each answer is known for its request")
    void eachAnswerIsKnown(String answered) {
        String name = answered.substring(0, answered.indexOf(' '));
        assertThat(app.answerTo("messages/is-answer '%s messages/read-message {%s}"
                .formatted(name, answered.substring(name.length() + 1)))).isEqualTo(YES);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[service {3.22.5.1} messages 1]",
            "[may all]",
            "[may [run debug]]",
            "[apps [[%/home/ada/notes/ {My notes} running] [%/home/ada/score/ {Scoreboard}]]]",
            "[app %/home/ada/notes/ {My notes} starts %main.reb for [mac web]]",
            "[app none]",
            "[files [%main.reb %lib/store.reb]]",
            "[saved %main.reb]",
            "[problems [[{missing ]} %main.reb 14]]]",
            "[missing [icon {the file icon.png is not there}]]",
            "[state idle]",
            "[state starting in android device {Pixel 7}]",
            "[state running in page at http://127.0.0.1:8080/4f/]",
            "[state stopped %main.reb 12 by error {store has no value}]",
            "[state failed {no phone is attached}]",
            "[printed {Saved 3 notes^/}]",
            "[breakpoints [[%main.reb 12 stands] [%lib/store.reb 4 kept if {empty? notes}]]]",
            "[tests started]",
            "[tested %tests/notes.reb {a note is added} passed]",
            "[tested %tests/notes.reb {a note is lost} failed {nothing says Lost} 9]",
            "[tests passed 7 failed 1 left-out 0]",
            "[packaging started]",
            "[packaging {Making the .deb}]",
            "[packaged linux %build/jebol/linux/notes.deb]",
            "[packaging ended]",
            "[llm on [run debug] joined {Claude Code}]",
            "[llm off]",
            "[worked {LLM} {runs the tests}]",
            "[refused {a message is one block}]",
            "[ending {it was asked to}]"})
    @DisplayName("each event is known")
    void eachEventIsKnown(String event) {
        assertThat(app.answerTo("messages/is-event messages/read-message {%s}".formatted(event))).isEqualTo(YES);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "was-done: yes",
            "[1 stop] was-done: yes",
            "Rebol [title: {x}] [1 stop]",
            "",
            "stop",
            "[1 stop"})
    @DisplayName("a text that is not one block is no message")
    void aTextThatIsNotOneBlockIsNoMessage(String text) {
        assertThat(app.answerTo("none? messages/read-message {%s}".formatted(text))).isEqualTo(YES);
        assertThat(app.answerTo("was-done")).isEqualTo(NO);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[1 stop (was-done: yes)]",
            "[1 open #(function! [[] [was-done: yes]])]",
            "[1 open #(object! [a: 1])]",
            "[1 evaluate :quit]",
            "[1 script {print 1} give [everything]]",
            "[1 package for [linux #(object! [a: 1])]]",
            "[1 run in cupboard]",
            "[1 fly]",
            "[1 step]",
            "[1 step sideways]",
            "[stop]",
            "[one stop]",
            "[]"})
    @DisplayName("a request with anything but plain values in their places is refused with a reason, and nothing of it is done")
    void anythingElseIsRefused(String request) {
        assertThat(app.answerTo("string? judge {%s}".formatted(request))).isEqualTo(YES);
        assertThat(app.answerTo("was-done")).isEqualTo(NO);
    }

    @Test
    @DisplayName("an answer for one request is not taken for another's")
    void anAnswerIsItsRequestsOwn() {
        assertThat(app.answerTo("messages/is-answer 'read [1 done [[%apps/]]]")).isEqualTo(NO);
        assertThat(app.answerTo("messages/is-answer 'fly [1 done]")).isEqualTo(NO);
    }

    @Test
    @DisplayName("a release, the editor, the LLM's own permission and the end of the service are the owner's alone")
    void whatIsTheOwnersAlone() {
        assertThat(app.answerTo("""
                equal? [owner owner owner owner] reduce [
                    judge "[1 release]" judge "[1 set editor {vi}]" judge "[1 allow on [run]]" judge "[1 end]"
                ]
                """)).isEqualTo(YES);
    }

    @Test
    @DisplayName("what is written is one line, and is read back as it was")
    void whatIsWrittenIsReadBack() {
        assertThat(app.answerTo("""
                sent: [printed "two^/lines, a } and ünïcode"]
                text: messages/write-message sent
                all [not find text newline  equal? sent messages/read-message text  true]
                """)).isEqualTo(YES);
        assertThat(app.answerTo("""
                sent: reduce [3 'open to file! "/home/ada/My notes [new]/"]
                equal? sent messages/read-message messages/write-message sent
                """)).isEqualTo(YES);
    }
}
