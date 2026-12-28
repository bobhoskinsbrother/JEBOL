package dev.jebol.application;

import dev.jebol.adapter.host.DesktopScreen;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
