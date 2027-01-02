package dev.jebol.application;

import dev.jebol.adapter.host.DesktopScreen;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AnAppDescribesItsWindowsTest {

    @TempDir
    Path scratch;

    private TheDevtoolsApp app;

    @BeforeEach
    void startApp() {
        app = TheDevtoolsApp.copiedInto(scratch).load("messages.reb").load("app-user.reb");
    }

    @Test
    @DisplayName("an app without windows has no picture even when one is requested")
    void hasNoWindows() {
        assertThat(app.answerTo("system/options/app-user/window-data none true")).isEqualTo("[windows []]");
    }

    @Test
    @DisplayName("the app reports named controls and the front window without painting either window")
    void describesBothWindows() {
        openWindows();
        assertThat(app.answerTo("""
                details: system/options/app-user/window-data none false
                all [
                    messages/is-answer 'list-windows append [1 succeeded] details
                    2 = length? details
                    2 = length? details/2
                    1 = details/2/1/1
                    2 = details/2/2/1
                    parse details/2/1 [integer! "Notes" 'size pair! into [into [
                        'button 'name 'add-note 'text "Add" 'position pair! 'size pair!
                    ]]]
                    parse details/2/2 [integer! "Save" 'size pair! 'front block!]
                ]
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a list keeps the order of its rows and an unchecked box and radio button still have values")
    void showsTheChoices() {
        app.answerTo("""
                view/no-wait [
                    loud: check "Loud"
                    small: radio "Small"
                    kinds: text-list ["one" "two" "three"]
                ]
                """);
        assertThat(app.answerTo("""
                details: system/options/app-user/window-data none false
                either messages/is-answer 'list-windows append [1 succeeded] details [
                    details/2/1/6
                ] ["Invalid answer"]
                """)).contains(
                "check name loud text \"Loud\" value \"off\"",
                "radio name small text \"Small\" value \"off\"",
                "text-list name kinds value {[\"one\" \"two\" \"three\"]}");
        assertThat(app.answerTo("""
                controls: system/options/app-user/list-faces first system/options/app-user/list-windows 0x0 copy []
                foreach control controls [if control/1/style = 'check [set-face control/1 true]]
                details: system/options/app-user/window-data none false
                details/2/1/6
                """)).contains("check name loud text \"Loud\" value \"on\"");
    }

    @Test
    @DisplayName("the same selected row and keyboard focus reach the service and the LLM")
    void preservesTheSelectedRowAndFocus() {
        app.answerTo("""
                view/no-wait [entry: field "Ann" kinds: text-list ["one" "two" "three"]]
                user: system/options/app-user
                set-face user/actions/face kinds 2
                guie/focal-face: user/actions/face entry
                """);
        assertThat(app.answerTo("""
                details: user/window-data none false
                either messages/is-answer 'list-windows append [1 succeeded] details [
                    details/2/1/6
                ] ["Invalid answer"]
                """)).contains("field name entry text \"Ann\" focused", "chosen \"two\"");
        assertThat(app.answerTo("user/describe-windows"))
                .contains("field entry \"Ann\", which has the keys", "with \"two\" chosen");
    }

    @Test
    @DisplayName("a key a step presses by name moves the cursor of the field that has the keys")
    void pressesAKeyByName() {
        app.answerTo("""
                view/no-wait [entry: field "abc"]
                user: system/options/app-user
                entry: user/actions/face entry
                focus entry
                move-cursor entry 'tail 1 none
                strikes: func [keys [block!]] [
                    foreach key keys [user/strike key loop 4 [wait [gui-event-port 0]]]
                    to tag! get-face entry
                ]
                """);

        assertThat(app.answerTo("""
                strikes [left #"1"]""")).isEqualTo("<ab1c>");
        assertThat(app.answerTo("""
                strikes [home #"2" right delete]""")).isEqualTo("<2a1c>");
        assertThat(app.answerTo("""
                strikes [end #"3"]""")).isEqualTo("<2a1c3>");
    }

    @Test
    @DisplayName("a key goes to the window that a step last clicked in, and to one opened since")
    void pressesAKeyInTheWindowClicked() {
        app.answerTo("""
                view/no-wait [entry: field "abc"]
                view/no-wait/options [other: field "xyz"] [offset: 600x400]
                user: system/options/app-user
                deliver: does [loop 4 [wait [gui-event-port 0]]]
                written: does [
                    to tag! rejoin [get-face user/actions/face entry " " get-face user/actions/face other]
                ]
                user/point 'down 'entry  user/point 'up 'entry  deliver
                user/strike 'home  user/strike #"1"  deliver
                """);
        assertThat(app.answerTo("written")).isEqualTo("<1abc xyz>");

        app.answerTo("""
                view/no-wait [third: field "new"]
                focus user/actions/face third
                user/strike 'home  user/strike #"2"  deliver
                """);
        assertThat(app.answerTo("to tag! get-face user/actions/face third")).isEqualTo("<2new>");
        assertThat(app.answerTo("written")).isEqualTo("<1abc xyz>");
    }

    @Test
    @DisplayName("sees takes the name of a face, and the words a word holds when no face has that name")
    void seesAWordsValue() {
        app.answerTo("""
                view/no-wait [entry: field "apples" text "some oranges here"]
                user: system/options/app-user
                shown: "oranges"
                absent: "pears"
                """);

        assertThat(app.answerTo("user/actions/sees entry")).isEqualTo("#(true)");
        assertThat(app.answerTo("user/actions/sees 'entry")).isEqualTo("#(true)");
        assertThat(app.answerTo("user/actions/sees shown")).isEqualTo("#(true)");
        assertThat(app.answerTo("user/actions/sees absent")).isEqualTo("#(false)");
        assertThat(app.answerTo("user/actions/sees gone")).isEqualTo("#(false)");
    }

    @Test
    @DisplayName("text a field hides is described as the dots the user sees, until the field shows it")
    void describesHiddenTextAsDots() {
        app.answerTo("""
                view/no-wait [pass: password-field "open sesame"]
                user: system/options/app-user
                """);

        assertThat(app.answerTo("user/describe-windows"))
                .contains("password-field pass ", "•••••••••••").doesNotContain("sesame");
        assertThat(app.answerTo("mold user/window-data none false")).doesNotContain("sesame");
        assertThat(app.answerTo("user/actions/sees {open sesame}")).isEqualTo("#(false)");

        app.answerTo("set-face/field user/actions/face pass false 'hidden");

        assertThat(app.answerTo("user/describe-windows")).contains("open sesame");
        assertThat(app.answerTo("user/actions/sees {open sesame}")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("tabs, a drop-down, a switch, a status and the two other lists say what they offer and what is chosen")
    void showsTheOtherControls() {
        openControls();
        assertThat(app.answerTo("""
                details: user/window-data none false
                either messages/is-answer 'list-windows append [1 succeeded] details [
                    details/2/1/6
                ] ["Invalid answer"]
                """)).contains(
                "tab-bar name pages value {[\"Notes\" \"Settings\"]} chosen \"Notes\"",
                "drop-down name place value {[\"Here\" \"There\"]} chosen \"Here\"",
                "switch name loud text \"Loud\" value \"off\"",
                "status-text name state text \"Ready\"",
                "compact-list name files value {[\"a.reb\" \"b.reb\"]}",
                "code-list name code value {[\"if x\" \"plain row\"]}");
        assertThat(app.answerTo("user/describe-windows"))
                .contains("tab-bar pages of [\"Notes\" \"Settings\"], with \"Notes\" chosen", "switch loud \"Loud\", off");
    }

    @Test
    @DisplayName("a tab, a drop-down's row once it is open, and a row of source are clicked by their words")
    void clicksTheOtherControls() {
        openControls();
        app.answerTo("user/take-steps {click \"Settings\"  click place  click \"There\"  click \"if x\"}");
        app.answerTo("until [wait [gui-event-port 0.1]  user/is-done?]");

        assertThat(app.answerTo("""
                reduce [user/results/1/2  get-face user/actions/face pages  get-face user/actions/face place
                    get-face user/actions/face code]"""))
                .isEqualTo("[\"\" 2 2 1]");
    }

    @Test
    @DisplayName("an expect that never comes true says how often its code was run, and runs it no more than that")
    void countsTheRunsOfAnExpect() {
        app.answerTo("""
                user: system/options/app-user
                looked: 0
                view/no-wait [button "Add"]
                user/take-steps {expect/within [looked: looked + 1 looked < 0] 0.5}
                until [wait [gui-event-port 0.05]  user/is-done?]
                """);

        assertThat(app.answerTo("looked > 1")).isEqualTo("#(true)");
        assertThat(app.answerTo("""
                equal? user/results/1/2 rejoin [
                    "expected [looked: looked + 1 looked < 0], which was #(false) after 0.5 seconds."
                    " Its code ran " looked " times: what is to be done once goes in a step before it"
                ]""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("an expect that is true at once runs its code once")
    void runsATrueExpectOnce() {
        app.answerTo("""
                user: system/options/app-user
                looked: 0
                view/no-wait [button "Add"]
                user/take-steps {expect [looked: looked + 1 looked > 0]}
                until [wait [gui-event-port 0.05]  user/is-done?]
                """);

        assertThat(app.answerTo("reduce [looked user/results/1/2]")).isEqualTo("[1 \"\"]");
    }

    @Test
    @DisplayName("a test whose code waits before it goes wrong fails under its own name, and those after it are judged by their own steps")
    void failsATestThatWaitsBeforeItsError() {
        assertThat(outcomesOf("""
                test "waits, then has a missing word" [expect/within [wait 0.02  no-such-word 1  true] 0.3]
                test "is right" [expect [true]]
                test "waits and is wrong" [expect/within [wait 0.02  1 = 2] 0.3]
                test "waits and is right" [expect [wait 0.02  1 = 1]]
                """)).isEqualTo("""
                [["waits, then has a missing word" "no-such-word has no value"] ["is right" ""] \
                ["waits and is wrong" "which was #(false)"] ["waits and is right" ""]]""");
    }

    @Test
    @DisplayName("code between the steps that waits is run once, and the steps after it only when it has finished")
    void runsWaitingCodeOnce() {
        assertThat(outcomesOf("""
                test "waits between steps" [
                    append done 'before
                    do [wait 0.05  append done 'waited]
                    append done 'after
                    expect [done = [before waited after]]
                ]
                test "goes wrong after waiting" [do [wait 0.05  no-such-word 1]]
                test "is right" [expect [true]]
                """)).isEqualTo("""
                [["waits between steps" ""] ["goes wrong after waiting" "no-such-word has no value"] ["is right" ""]]""");
    }

    @ParameterizedTest
    @ValueSource(strings = {"break", "continue", "throw 1", "exit", "return true", "wait 0.02 break"})
    @DisplayName("code that leaves an expect or a step part-way fails its test")
    void failsATestThatIsLeft(String leaving) {
        assertThat(outcomesOf("""
                test "leaves an expect" [expect/within [%1$s true] 0.2]
                test "is right" [expect [true]]
                test "leaves a step" [do [%1$s]]
                test "is right too" [expect [true]]
                """.formatted(leaving))).isEqualTo("""
                [["leaves an expect" "left"] ["is right" ""] ["leaves a step" "left"] ["is right too" ""]]""");
    }

    @Test
    @DisplayName("a key that does not exist fails its own test, and the app and the tests after it go on")
    void failsATestThatPressesAKeyThereIsNot() {
        assertThat(outcomesOf("""
                test "presses no key" [press 'shift-enter]
                test "presses a key" [press 'enter  press 'f1  press 'left  press #"a"]
                test "is right" [expect [true]]
                """)).isEqualTo("""
                [["presses no key" "there is no key named shift-enter"] ["presses a key" ""] ["is right" ""]]""");
    }

    @Test
    @DisplayName("steps given while the code of earlier ones still waits are done, and the earlier code's error is not theirs")
    void startsAfreshWhileOldCodeWaits() {
        app.answerTo("""
                user: system/options/app-user
                view/no-wait [button "Add"]
                user/take-steps {do [
                    user/take-steps "expect [released: true]  expect [released]"
                    wait 0.1
                    no-such-word 1
                ]}
                give-up: now/precise + 0:00:10
                until [wait [gui-event-port 0.02]  any [user/is-done?  now/precise > give-up]]
                """);

        assertThat(app.answerTo("reduce [released length? user/results user/results/1/2]"))
                .isEqualTo("[#(true) 1 \"\"]");
    }

    @Test
    @DisplayName("a click waits for an action that is still running, and what is expected is looked at meanwhile")
    void clicksAfterTheActionThatRuns() {
        app.answerTo("""
                user: system/options/app-user
                done: copy []
                deep: deepest: 0
                view/no-wait [
                    button "Move" do [
                        deep: deep + 1  deepest: max deep deepest
                        append done 'moves  loop 5 [wait 0.02]  append done 'moved
                        deep: deep - 1
                    ]
                    button "Fail" do [append done 'fails  do make error! "no"]
                ]
                user/take-steps {
                    click "Move"  expect [done = [moves]]
                    loop 12 [click "Move"]  press 'tab
                    expect [(length? done) = 26]
                }
                until [wait [gui-event-port 0.02]  user/is-done?]
                """);

        assertThat(app.answerTo("reduce [deepest empty? user/results/1/2]")).isEqualTo("[1 #(true)]");
        assertThat(app.answerTo("done = collect [loop 13 [keep [moves moved]]]")).isEqualTo("#(true)");
        app.answerTo("""
                user/take-steps {click "Fail"}
                try [loop 9 [wait 0.02]]
                clear done
                user/take-steps {click "Move"}
                loop 9 [wait 0.02]
                """);
        assertThat(app.answerTo("done")).isEqualTo("[moves moved]");
    }

    @Test
    @DisplayName("a click whose code asks a question lets the next steps answer it")
    void answersAQuestionTheClickAsks() {
        assertThat(outcomesOf("""
                test "answers a question" [
                    click "Ask"
                    expect [sees "Really?"]
                    click "Yes"
                    expect [answered]
                    expect [not sees "Really?"]
                ]
                """)).isEqualTo("""
                [["answers a question" ""]]""");
    }

    private String outcomesOf(String tests) {
        app.answerTo("""
                user: system/options/app-user
                done: copy []
                answered: false
                view/no-wait [button "Ask" do [answered: request/ask "Clear" "Really?"]]
                user/take-tests {%s} none
                give-up: now/precise + 0:00:20
                until [wait [gui-event-port 0.02]  any [user/is-done?  now/precise > give-up]]
                """.formatted(tests));
        return app.answerTo("""
                collect [
                    foreach result user/results [
                        why: result/2
                        foreach known ["no-such-word has no value" "which was #(false)" "left"] [
                            if find result/2 known [why: known]
                        ]
                        keep/only reduce [result/1 why]
                    ]
                ]""");
    }

    private void openControls() {
        app.answerTo("""
                user: system/options/app-user
                view/no-wait [
                    pages: tab-bar ["Notes" "Settings"]
                    place: drop-down ["Here" "There"]
                    loud: switch "Loud"
                    state: status-text "Ready"
                    files: compact-list ["a.reb" "b.reb"]
                    code: code-list [[keyword "if" plain " x"] "plain row"]
                ]
                """);
    }

    @Test
    @DisplayName("the app paints the front window by default or the one named by number")
    void paintsTheChosenWindow(@TempDir Path painting) {
        app = TheDevtoolsApp.copiedInto(painting,
                DesktopScreen.onThisMachine(AnInterpreter.standardPorts().carriedFiles()))
                .load("messages.reb").load("app-user.reb");
        assertThat(app.answerTo("""
                first-window: make gob! [size: 50x30 color: red]
                second-window: make gob! [size: 60x40 color: blue]
                system/view/screen-gob: make gob! []
                append append system/view/screen-gob first-window second-window
                front: system/options/app-user/window-data none true
                back: system/options/app-user/window-data 1 true
                all [
                    messages/is-answer 'list-windows append [2 succeeded] front
                    messages/is-answer 'list-windows append [3 succeeded] back
                    front/3 = 'picture
                    front/4 = encode 'png to-image second-window
                    back/4 = encode 'png to-image first-window
                    back/4 <> front/4
                ]
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a window number outside the open windows cannot silently select the front window")
    void refusesAMissingWindow() {
        openWindows();
        assertThat(app.answerTo("""
                all [
                    not none? find form try [system/options/app-user/window-data 0 true] "No such window"
                    not none? find form try [system/options/app-user/window-data 3 true] "No such window"
                ]
                """)).isEqualTo("#(true)");
    }

    private void openWindows() {
        app.answerTo("""
                first-window: view/no-wait/options [add-note: button "Add"] [title: "Notes"]
                second-window: view/no-wait/options [button "Save changes"] [title: "Save"]
                """);
    }
}
