package org.jebol.application;

import org.jebol.domain.host.DeclaredApp;
import org.jebol.domain.host.GuiLook;
import org.jebol.domain.host.HostService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class TheLookIsSaidInVidTest {

    private static final String FACE_FINDER = """
            face-named: func [window name /local found walk] [
                walk: func [gob] [
                    foreach sub any [gob/pane []] [
                        if all [object? sub/data name = select sub/data 'name] [found: sub/data]
                        walk sub
                    ]
                ]
                walk window
                found
            ]
            looks-of: func [window names] [
                collect [foreach name names [keep select face-named window name 'look]]
            ]""";

    private final StringBuilder printed = new StringBuilder();

    private final RecordingScreen screen = RecordingScreen.measure(1024, 768);

    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withScreen(screen),
            printed::append,
            Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(50)));

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private String looksIn(String layout, String names) {
        answerTo(FACE_FINDER);
        String answer = answerTo("w: view/no-wait " + layout + "  looks-of w " + names);
        assertThat(printed.toString()).doesNotContain("GUI ERROR");
        return answer;
    }

    @Test
    @DisplayName("a face in a layout that says no look has the app's look, material when there is no app")
    void noLookIsTheAppsOrMaterial() {
        assertThat(looksIn("[go: button {Go}]", "[go]")).isEqualTo("[material]");
    }

    @Test
    @DisplayName("an app that declares r3-2010 gives its windows' faces that look")
    void theAppsLookIsEachWindows() {
        interpreter.declareApp(DeclaredApp.withLook(GuiLook.R3_2010));

        assertThat(looksIn("[go: button {Go}]", "[go]")).isEqualTo("[r3-2010]");
    }

    @Test
    @DisplayName("look in a layout applies to the faces after it, and not to those before")
    void lookAppliesToTheFacesAfterIt() {
        assertThat(looksIn("[before: button {A} look r3-2010 after: button {B} last: field]", "[before after last]"))
                .isEqualTo("[material r3-2010 r3-2010]");
    }

    @Test
    @DisplayName("a panel takes the look said before it, and the faces inside it take the panel's")
    void aPanelPassesItsLookIn() {
        assertThat(looksIn("[look r3-2010 box: panel [inside: button {A}]]", "[box inside]"))
                .isEqualTo("[r3-2010 r3-2010]");
    }

    @Test
    @DisplayName("look inside a panel changes that panel's faces and none outside it")
    void lookInsideAPanelStaysInIt() {
        assertThat(looksIn("[box: panel [look r3-2010 inside: button {A}] outside: button {B}]",
                "[box inside outside]"))
                .isEqualTo("[material r3-2010 material]");
    }

    @Test
    @DisplayName("look in a layout overrides the app's, both ways")
    void aLayoutOverridesTheApp() {
        interpreter.declareApp(DeclaredApp.withLook(GuiLook.R3_2010));

        assertThat(looksIn("[old: button {A} look material new: button {B}]", "[old new]"))
                .isEqualTo("[r3-2010 material]");
    }

    @Test
    @DisplayName("look takes a word held in a variable, as the dialect's other words do")
    void lookTakesAVariable() {
        answerTo("chosen: 'r3-2010");

        assertThat(looksIn("[look chosen go: button {Go}]", "[go]")).isEqualTo("[r3-2010]");
    }

    @Test
    @DisplayName("a second window starts from the app's look again, whatever the first one said")
    void eachWindowStartsFromTheApp() {
        answerTo(FACE_FINDER);
        answerTo("first-window: view/no-wait [look r3-2010 one: button {A}]");

        assertThat(answerTo("second-window: view/no-wait [two: button {B}]  looks-of second-window [two]"))
                .isEqualTo("[material]");
    }

    @Test
    @DisplayName("a look the GUI does not have prints the GUI's error naming it, halts the run and opens nothing, as an unknown style does")
    void anUnknownLookHalts() {
        String source = """
                try [view/no-wait [look gold button {A}]]
                print {carried on}""";
        interpreter.defineNewWordsIn(source);

        ScriptOutcome outcome = interpreter.run(source);

        assertThat(outcome.succeeded()).isFalse();
        assertThat(printed.toString())
                .contains("** GUI ERROR: Unknown look: gold")
                .doesNotContain("carried on");
        assertThat(screen.listWhatOpened()).isEmpty();
    }

    @Test
    @DisplayName("a face is drawn, sized and acted on by its own look's style, and a look without a style of that name uses the 2010 one")
    void aFaceUsesItsOwnLooksStyle() {
        answerTo(FACE_FINDER);
        answerTo("""
                load-gui
                guie/looks/material: make map! reduce [
                    'button make guie/styles/button [
                        facets: make facets [area-color: 1.2.3]
                        faced: make faced [area-color: 1.2.3]
                    ]
                ]""");

        assertThat(answerTo("""
                w: view/no-wait [new: button {A} look r3-2010 old: button {B} plain: field]
                reduce [
                    get-facet face-named w 'new 'area-color
                    get-facet face-named w 'old 'area-color
                    same? style-of face-named w 'plain select guie/styles 'field
                ]"""))
                .isEqualTo("[1.2.3 60.70.150 #(true)]");
    }
}
