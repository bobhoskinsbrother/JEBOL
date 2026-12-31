package dev.jebol.application;

import dev.jebol.domain.host.ColourScheme;
import dev.jebol.domain.host.DeclaredApp;
import dev.jebol.domain.host.GuiLook;
import dev.jebol.domain.host.HostService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class TheLookFollowsTheSystemTest {

    private static final int SEED = 0x0078D7;
    private static final String DARK_PRIMARY = "165.200.254";
    private static final String DARK_ON_PRIMARY = "0.49.93";
    private static final String DARK_SURFACE = "17.19.24";
    private static final String DARK_SURFACE_CONTAINER_LOW = "25.28.32";
    private static final String DARK_ON_SURFACE = "225.226.233";
    private static final String LIGHT_PRIMARY = "59.96.143";

    private static final String HELPERS = """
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
            fill-of: func [face] [select face/gob/draw 'fill-pen]
            look-of: func [window name] [select face-named window name 'look]
            font-of: func [face /local text] [
                text: any [select face/gob/draw 'text  face/gob/text  select face/gob/pane/1 'text]
                select text 'font
            ]""";

    private final RecordingScreen screen = RecordingScreen.measure(1024, 768);

    private Interpreter interpreterIn(GuiLook look) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(screen),
                text -> {
                },
                Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(50)));
        interpreter.declareApp(new DeclaredApp(OptionalInt.of(SEED), look));
        answerTo(interpreter, HELPERS);
        return interpreter;
    }

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"LIGHT, light", "DARK, dark"})
    @DisplayName("colour-scheme? is the word for what the system shows its own windows in")
    void aScriptAsksTheSystem(ColourScheme shown, String word) {
        screen.turn(shown);
        assertThat(answerTo(interpreterIn(GuiLook.MATERIAL), "colour-scheme?")).isEqualTo(word);
    }

    @Test
    @DisplayName("colour-scheme? is light where there is no screen")
    void noScreenIsLight() {
        Interpreter interpreter = Interpreter.createOn(AnInterpreter.standardPorts(), text -> {
        }, Bounds.standard().grant(HostService.WINDOWS));
        assertThat(answerTo(interpreter, "colour-scheme?")).isEqualTo("light");
    }

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({"LIGHT, material", "DARK, material-dark"})
    @DisplayName("an app whose look is material-auto has the look the system calls for, and each face records which it is")
    void autoIsTheSystems(ColourScheme shown, String look) {
        screen.turn(shown);
        assertThat(answerTo(interpreterIn(GuiLook.MATERIAL_AUTO), """
                w: view/no-wait [go: button {Go} box: panel [inside: field]]
                reduce [look-of w 'go look-of w 'box look-of w 'inside]"""))
                .isEqualTo("[" + look + " " + look + " " + look + "]");
    }

    @Test
    @DisplayName("an app whose look is material stays light when the system is dark")
    void materialStaysLight() {
        screen.turn(ColourScheme.DARK);
        assertThat(answerTo(interpreterIn(GuiLook.MATERIAL), """
                w: view/no-wait [go: button {Go}]
                reduce [look-of w 'go fill-of face-named w 'go]"""))
                .isEqualTo("[material " + LIGHT_PRIMARY + "]");
    }

    @Test
    @DisplayName("the system's setting is read again for each window, and a window already open keeps its look")
    void eachWindowReadsTheSystem() {
        Interpreter interpreter = interpreterIn(GuiLook.MATERIAL_AUTO);
        answerTo(interpreter, "by-day: view/no-wait [one: button {A}]");
        screen.turn(ColourScheme.DARK);

        assertThat(answerTo(interpreter, """
                by-night: view/no-wait [two: button {B}]
                reduce [look-of by-day 'one look-of by-night 'two fill-of face-named by-day 'one]"""))
                .isEqualTo("[material material-dark " + LIGHT_PRIMARY + "]");
    }

    @Test
    @DisplayName("material-dark draws a button in the dark scheme's primary, its label in on-primary, over the dark surface")
    void theDarkLooksColours() {
        assertThat(answerTo(interpreterIn(GuiLook.MATERIAL_DARK), """
                w: view/no-wait [go: button {Go} box: panel [said: text {Hello}]]
                label: font-of face-named w 'go
                body: font-of face-named w 'said
                back: w/pane/1/data
                reduce [
                    fill-of face-named w 'go  label/color
                    fill-of back  fill-of face-named w 'box  body/color
                ]"""))
                .isEqualTo("[" + String.join(" ", DARK_PRIMARY, DARK_ON_PRIMARY, DARK_SURFACE,
                        DARK_SURFACE_CONTAINER_LOW, DARK_ON_SURFACE) + "]");
    }

    @Test
    @DisplayName("one window may hold a light panel, a dark one and a 2010 one, each in its own colours")
    void looksSitSideBySide() {
        assertThat(answerTo(interpreterIn(GuiLook.MATERIAL), """
                w: view/no-wait [
                    day: button {A}
                    panel [look material-dark night: button {B}]
                    panel [look r3-2010 old: button {C}]
                    again: button {D}
                ]
                reduce [
                    fill-of face-named w 'day fill-of face-named w 'night
                    look-of w 'old fill-of face-named w 'again
                ]"""))
                .isEqualTo("[" + LIGHT_PRIMARY + " " + DARK_PRIMARY + " r3-2010 " + LIGHT_PRIMARY + "]");
    }

    @Test
    @DisplayName("only the looks that are used are made")
    void looksAreMadeWhenUsed() {
        assertThat(answerTo(interpreterIn(GuiLook.MATERIAL_DARK), """
                view/no-wait [button {Go}]
                words-of guie/looks""")).isEqualTo("[material-dark]");
        assertThat(answerTo(interpreterIn(GuiLook.R3_2010), """
                view/no-wait [button {Go}]
                words-of guie/looks""")).isEqualTo("[]");
    }

    @ParameterizedTest(name = "in {0}, made {1}")
    @CsvSource({
            "MATERIAL, before, 255.255.255, 59.96.143",
            "MATERIAL, after, 255.255.255, 59.96.143",
            "MATERIAL_DARK, before, 0.49.93, 165.200.254",
            "MATERIAL_DARK, after, 0.49.93, 165.200.254"
    })
    @DisplayName("a style an app makes from the GUI's is drawn in the look of the face that uses it")
    void anAppsStyleFollowsTheLook(GuiLook look, String when, String label, String fill) {
        Interpreter interpreter = interpreterIn(look);
        answerTo(interpreter, when.equals("before") ? "load-gui" : "view/no-wait [button {First}]");

        assertThat(answerTo(interpreter, """
                stylize [wide-button: button [facets: [max-size: 900x40]]]
                w: view/no-wait [go: wide-button {Go}]
                label: font-of face-named w 'go
                reduce [label/color fill-of face-named w 'go get-facet face-named w 'go 'max-size]"""))
                .isEqualTo("[" + label + " " + fill + " 900x40]");
    }

    @Test
    @DisplayName("an app that makes its styles in a MAKE-STYLES of its own may do so again after a window has opened")
    void anAppsOwnNamesAreItsOwn() {
        Interpreter interpreter = interpreterIn(GuiLook.MATERIAL);
        String making = """
                make-styles: does [load-gui  stylize [wide-button: button [facets: [max-size: 900x40]]]]
                make-styles
                w: view/no-wait [go: wide-button {Go}]
                get-facet face-named w 'go 'max-size""";

        assertThat(answerTo(interpreter, making)).isEqualTo("900x40");
        assertThat(answerTo(interpreter, making)).isEqualTo("900x40");
    }

    @Test
    @DisplayName("a style an app makes is still the 2010 one where the look is r3-2010")
    void anAppsStyleIn2010() {
        assertThat(answerTo(interpreterIn(GuiLook.MATERIAL), """
                load-gui
                stylize [wide-button: button [facets: [max-size: 900x40]]]
                w: view/no-wait [look r3-2010 go: wide-button {Go}]
                get-facet face-named w 'go 'area-color""")).isEqualTo("60.70.150");
    }
}
