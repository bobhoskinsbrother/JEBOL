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
                check: func [text] [messages/check-request messages/read-message text]
                """);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[1 list-dir %/home/ada/]",
            "[2 create-app %/home/ada/my-notes/]",
            "[2 create-app %/home/ada/my-notes/ title {My notes} id {org.ada.notes} platforms [mac web]]",
            "[3 open-app %/C/Users/Ada/My%20notes/]",
            "[4 leave-app]",
            "[5 forget-app %/home/ada/old/]",
            "[6 read-file %lib/store.reb]",
            "[6 get-changes]",
            "[6 get-changes %main.reb context 3]",
            "[6 start-session]",
            "[7 open-in-editor %main.reb]",
            "[7 open-in-editor %main.reb 12]",
            "[8 set-editor {code -g}]",
            "[8 set-java %/usr/lib/jvm/java-25/]",
            "[9 stop-service]",
            "[10 run-app]",
            "[10 run-app place window]",
            "[10 run-app place android device {Pixel 7} pause-on-errors every until-output {ready} timeout 60]",
            "[10 run-app place page port 8080]",
            "[11 get-app-status]",
            "[11 get-app-status until-output {saved} timeout 10]",
            "[12 restart-app timeout 60]",
            "[13 stop-app]",
            "[14 set-breakpoint %main.reb 12]",
            "[14 set-breakpoint %main.reb 12 condition {1 < length? notes}]",
            "[14 set-breakpoint %main.reb 12 message {there are {length? notes}}]",
            "[15 clear-breakpoints]",
            "[15 clear-breakpoints %main.reb]",
            "[15 clear-breakpoints %main.reb 12]",
            "[16 pause-on-errors none]",
            "[17 pause]",
            "[18 resume]",
            "[18 resume until-output {done} timeout 5]",
            "[19 run-to-line %main.reb 20]",
            "[19 run-to-line %main.reb 20 timeout 5]",
            "[20 step-into]",
            "[20 step-over timeout 5]",
            "[20 step-out]",
            "[21 list-calls]",
            "[22 list-variables 1]",
            "[22 list-variables 1 with-references]",
            "[23 inspect-value 14]",
            "[23 inspect-value {customer/address} call 2]",
            "[24 set-variable 14 {text} {{Buy bread}}]",
            "[25 evaluate-code {1 + 1}]",
            "[25 evaluate-code {notes} target app call 2 timeout 10]",
            "[26 run-script %found.reb grant [read clock] folder %data/ timeout 5]",
            "[26 run-script {print now}]",
            "[27 describe-word {append}]",
            "[28 describe-dialect draw {box}]",
            "[29 check-dialect layout {button {Add}} target session]",
            "[30 list-windows]",
            "[30 list-windows window 1 with-picture]",
            "[31 perform-steps {click {Add}} timeout 30]",
            "[32 repeat-steps]",
            "[33 run-tests]",
            "[33 run-tests file %tests/notes.reb name {a note is added} place browser timeout 120]",
            "[34 stop-tests]",
            "[35 package-app platforms [linux web] as-service]",
            "[36 package-release platforms [android]]",
            "[37 stop-packaging]",
            "[38 allow-llm [run debug test]]",
            "[39 block-llm]"})
    @DisplayName("each request is taken as it is written")
    void eachRequestIsTaken(String request) {
        assertThat(app.answerTo("word? check {%s}".formatted(request))).isEqualTo(YES);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "list-dir [1 succeeded [[%apps/] [%notes/ app {My notes}] [%todo.txt]]]",
            "create-app [1 succeeded %/home/ada/my-notes/]",
            "open-app [1 succeeded]",
            "read-file [1 succeeded text {Rebol [title: {Notes}]}]",
            "get-changes [1 succeeded []]",
            "get-changes [1 succeeded [[%main.reb [[old-line 4 new-line 4 lines [unchanged {a: 1} removed {b: 2} added {b: 3} added {c: 4}]]]]]]",
            "get-changes [1 succeeded [[%icon.png []]]]",
            "run-app [1 succeeded app-state [running place window] output {} load-problems []]",
            "get-app-status [1 succeeded app-state [paused %main.reb 12 reason breakpoint] output {Saved^/} load-problems [] seconds-since-save 3]",
            "get-app-status [1 succeeded app-state [paused reason error {main.reb cannot be loaded}] output {} load-problems [[{missing ]} %main.reb 14]]]",
            "get-app-status [1 succeeded app-state [awaiting-browser place page address http://127.0.0.1:8080/4f/] output {} load-problems []]",
            "restart-app [1 succeeded app-state [running place window] output {} load-problems []]",
            "resume [1 succeeded app-state [ended reason {The app ended by itself}] output {} load-problems []]",
            "run-to-line [1 succeeded app-state [paused %main.reb 20 reason request] output {} load-problems []]",
            "step-over [1 succeeded app-state [paused %main.reb 13 reason step] output {} load-problems []]",
            "set-breakpoint [1 succeeded verified 13]",
            "set-breakpoint [1 succeeded pending 12]",
            "list-calls [1 succeeded [[1 {save-note} %main.reb 12] [2 {on-click} %main.reb 30]]]",
            "list-variables [1 succeeded [[{Local} [[{text} {{Buy milk}}] [{notes} {[...]} 14]]]]]",
            "list-variables [1 succeeded [[{Local} [[{text} {{Buy milk}}]] 7]]]",
            "inspect-value [1 succeeded value {[{Buy milk}]} contents [[{1} {{Buy milk}}]]]",
            "set-variable [1 succeeded value {{Buy bread}}]",
            "evaluate-code [1 succeeded value {[1 2]} type block! reference 15 output {}]",
            "run-script [1 succeeded outcome {it ended by itself} output {} service-requests [{read %/etc/}]]",
            "describe-word [1 succeeded text {APPEND takes...}]",
            "list-windows [1 succeeded windows [[1 {My notes} size 400x300 front [[button name add text {Add} position 10x10 size 80x24]]]] picture #{89504E47}]",
            "run-tests [1 succeeded passed 7 failed 1 skipped 0]",
            "run-tests [1 succeeded passed 7 failed 1 skipped 2 time-ran-out {The 5 seconds ran out.} results []]",
            "package-app [1 succeeded [linux %build/jebol/linux/notes.deb web %build/jebol/web/]]",
            "allow-llm [1 succeeded]",
            "package-app [1 failed reason {Android's SDK is not here}]"})
    @DisplayName("each answer is known for its request")
    void eachAnswerIsKnown(String answered) {
        String name = answered.substring(0, answered.indexOf(' '));
        assertThat(app.answerTo("messages/is-answer '%s messages/read-message {%s}"
                .formatted(name, answered.substring(name.length() + 1)))).isEqualTo(YES);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[service-version release {3.22.5.1} messages 1]",
            "[permissions all]",
            "[permissions [run debug]]",
            "[recent-apps [[%/home/ada/notes/ {My notes} running] [%/home/ada/score/ {Scoreboard}]]]",
            "[current-app %/home/ada/notes/ title {My notes} entry %main.reb platforms [mac web]]",
            "[current-app none]",
            "[script-files [%main.reb %lib/store.reb]]",
            "[changed-files since 27-Dec-2026/9:15:00 []]",
            "[changed-files since 27-Dec-2026/9:15:00 [[%icon.png modified]]]",
            "[changed-files unavailable reason {git is not installed}]",
            "[changed-files since 27-Dec-2026/9:15:00 [[%main.reb modified added 12 removed 3] [%lib/new.reb created added 40 removed 0] [%old.reb deleted added 0 removed 9]]]",
            "[load-problems [[{missing ]} %main.reb 14]]]",
            "[missing-settings [icon {the file icon.png is not there}]]",
            "[breakpoints [[%main.reb 12 verified] [%lib/store.reb 4 pending condition {empty? notes}]]]",
            "[app-state idle]",
            "[app-state starting place android device {Pixel 7}]",
            "[app-state running place page address http://127.0.0.1:8080/4f/]",
            "[app-state paused %main.reb 12 reason error {store has no value}]",
            "[app-state failed reason {no phone is attached}]",
            "[llm-permissions [run debug]]",
            "[llm-permissions blocked]",
            "[file-saved %main.reb]",
            "[app-output-printed {Saved 3 notes^/}]",
            "[tests-started]",
            "[test-passed %tests/notes.reb name {a note is added}]",
            "[test-failed %tests/notes.reb name {a note is lost} reason {nothing says Lost} line 9]",
            "[tests-finished passed 7 failed 1 skipped 0]",
            "[packaging-started]",
            "[packaging-output-printed {Making the .deb}]",
            "[package-created linux %build/jebol/linux/notes.deb]",
            "[packaging-finished]",
            "[llm-connected name {Claude Code}]",
            "[llm-disconnected name {Claude Code}]",
            "[action-performed by {LLM} description {ran the tests}]",
            "[message-rejected reason {a message is one block}]",
            "[service-stopped reason {stop-service was requested}]"})
    @DisplayName("each event is known")
    void eachEventIsKnown(String event) {
        assertThat(app.answerTo("messages/is-event messages/read-message {%s}".formatted(event))).isEqualTo(YES);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "was-done: yes",
            "[1 stop-app] was-done: yes",
            "Rebol [title: {x}] [1 stop-app]",
            "",
            "stop-app",
            "[1 stop-app"})
    @DisplayName("a text that is not one block is no message")
    void aTextThatIsNotOneBlockIsNoMessage(String text) {
        assertThat(app.answerTo("none? messages/read-message {%s}".formatted(text))).isEqualTo(YES);
        assertThat(app.answerTo("was-done")).isEqualTo(NO);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[1 stop-app (was-done: yes)]",
            "[1 open-app #(function! [[] [was-done: yes]])]",
            "[1 open-app #(object! [a: 1])]",
            "[1 evaluate-code :quit]",
            "[1 run-script {print 1} grant [everything]]",
            "[1 package-app platforms [linux #(object! [a: 1])]]",
            "[1 run-app place cupboard]",
            "[1 run-to-line %main.reb]",
            "[1 fly]",
            "[stop-app]",
            "[one stop-app]",
            "[]"})
    @DisplayName("a request with anything but plain values in their places is refused with a reason, and nothing of it is done")
    void anythingElseIsRefused(String request) {
        assertThat(app.answerTo("string? check {%s}".formatted(request))).isEqualTo(YES);
        assertThat(app.answerTo("was-done")).isEqualTo(NO);
    }

    @Test
    @DisplayName("an answer for one request is not taken for another's")
    void anAnswerIsItsRequestsOwn() {
        assertThat(app.answerTo("messages/is-answer 'list-dir [1 succeeded [[%apps/]]]")).isEqualTo(YES);
        assertThat(app.answerTo("messages/is-answer 'read-file [1 succeeded [[%apps/]]]")).isEqualTo(NO);
        assertThat(app.answerTo("messages/is-answer 'fly [1 succeeded]")).isEqualTo(NO);
    }

    @Test
    @DisplayName("a release, the editor, the LLM's own permission and the end of the service are the owner's alone")
    void whatIsTheOwnersAlone() {
        assertThat(app.answerTo("""
                equal? [owner owner owner owner] reduce [
                    check "[1 package-release]" check "[1 set-editor {vi}]"
                    check "[1 allow-llm [run]]" check "[1 stop-service]"
                ]
                """)).isEqualTo(YES);
    }

    @Test
    @DisplayName("what is written is one line, and is read back as it was")
    void whatIsWrittenIsReadBack() {
        assertThat(app.answerTo("""
                sent: [app-output-printed "two^/lines, a } and ünïcode"]
                text: messages/write-message sent
                all [not find text newline  equal? sent messages/read-message text  true]
                """)).isEqualTo(YES);
        assertThat(app.answerTo("""
                sent: reduce [3 'open-app to file! "/home/ada/My notes [new]/"]
                equal? sent messages/read-message messages/write-message sent
                """)).isEqualTo(YES);
    }
}
