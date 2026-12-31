package dev.jebol.application;

import dev.jebol.domain.host.DeclaredApp;
import dev.jebol.domain.host.GuiLook;
import dev.jebol.domain.host.HostService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class ARequesterIsDrawnInItsLookTest {

    private static final int SEED = 0x0078D7;
    private static final String SURFACE_CONTAINER_HIGH = "231.232.238";
    private static final String ON_SURFACE = "25.28.32";
    private static final String ON_SURFACE_VARIANT = "67.71.78";
    private static final String ALERT_RED = "240.100.80";
    private static final String SILVER = "192.192.192";
    private static final String LONG_MESSAGE = "append/dup copy {} {A message that goes on. } 80";

    private static final String LOOKING_WHILE_OPEN = """
            load-gui
            opened: question: seen: none
            answering: open [scheme: 'event]
            answering/awake: func [event] [
                opened: last system/view/screen-gob/pane
                seen: try question
                close-win-face/result first opened/data/faces true
                append system/ports/system/data gui-event-port
                false
            ]
            each-face: func [action /local walk] [
                walk: func [gob] [
                    foreach sub any [gob/pane []] [
                        if all [object? sub/data same? sub sub/data/gob] [action sub/data]
                        walk sub
                    ]
                ]
                walk opened
            ]
            faces-of: func [style /local found] [
                found: copy []
                each-face func [face] [if style = face/style [append found face]]
                found
            ]
            fills: func [/local found] [
                found: copy []
                each-face func [face] [append found any [select face/facets 'area-color []]]
                found
            ]
            text-of: func [face] [
                any [
                    face/gob/text
                    select any [face/gob/draw []] 'text
                    get in first face/gob/pane 'text
                ]
            ]
            font-of: func [face /local font] [
                font: select text-of face 'font
                reduce [font/color font/size]
            ]
            right-edge: func [face] [
                face/gob/size/x + first second map-gob-offset/reverse face/gob 0x0
            ]
            while-open: func [ask [block!] what [block!]] [
                question: what
                append system/ports/system make event! [type: 'custom port: answering]
                do ask
                seen
            ]""";

    private final StringBuilder printed = new StringBuilder();

    private Interpreter interpreterIn(GuiLook look, int wide, int high) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(RecordingScreen.measure(wide, high)),
                printed::append,
                Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(50)));
        interpreter.declareApp(new DeclaredApp(OptionalInt.of(SEED), look));
        answerTo(interpreter, LOOKING_WHILE_OPEN);
        return interpreter;
    }

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String whileOpen(Interpreter interpreter, String ask, String question) {
        return answerTo(interpreter, "while-open [" + ask + "] [" + question + "]");
    }

    @ParameterizedTest
    @EnumSource(GuiLook.class)
    @DisplayName("loading the GUI and opening a window prints nothing")
    void loadingPrintsNothing(GuiLook look) {
        answerTo(interpreterIn(look, 1024, 768), "view/no-wait [title {Notes}]");

        assertThat(printed).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(GuiLook.class)
    @DisplayName("a requester's window has the requester's title")
    void windowTitle(GuiLook look) {
        assertThat(whileOpen(interpreterIn(look, 1024, 768),
                "request {Notes} {It is saved}", "opened/text = {Notes}")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("in material, an alert is surface-container-high, and has neither the 2010 red nor its silver")
    void materialSurface() {
        assertThat(whileOpen(interpreterIn(GuiLook.MATERIAL, 1024, 768), "alert {Hello, Ada}", "fills"))
                .startsWith("[" + SURFACE_CONTAINER_HIGH)
                .doesNotContain(ALERT_RED)
                .doesNotContain(SILVER);
    }

    @Test
    @DisplayName("in material-dark, an alert is the dark scheme's surface-container-high, its title in the dark on-surface")
    void darkSurface() {
        Interpreter interpreter = interpreterIn(GuiLook.MATERIAL_DARK, 1024, 768);

        assertThat(whileOpen(interpreter, "alert {Hello, Ada}", "fills")).startsWith("[40.42.47");
        assertThat(whileOpen(interpreter, "alert {Hello, Ada}", "font-of first faces-of 'dialog-title"))
                .isEqualTo("[225.226.233 24]");
        assertThat(whileOpen(interpreter, "alert {Hello, Ada}", "font-of first faces-of 'doc"))
                .isEqualTo("[195.198.207 14]");
    }

    @Test
    @DisplayName("in material, the title is 24 in on-surface and the message 14 in on-surface-variant")
    void materialType() {
        Interpreter interpreter = interpreterIn(GuiLook.MATERIAL, 1024, 768);

        assertThat(whileOpen(interpreter, "alert {Hello, Ada}", "font-of first faces-of 'dialog-title"))
                .isEqualTo("[" + ON_SURFACE + " 24]");
        assertThat(whileOpen(interpreter, "alert {Hello, Ada}", "font-of first faces-of 'doc"))
                .isEqualTo("[" + ON_SURFACE_VARIANT + " 14]");
    }

    @Test
    @DisplayName("in material, a message is as high as its text, and only a long one scrolls")
    void materialMessageHeight() {
        Interpreter interpreter = interpreterIn(GuiLook.MATERIAL, 1024, 768);

        assertThat(whileOpen(interpreter, "alert {Hello, Ada}",
                "reduce [opened/size/y < 200 length? faces-of 'scroller]")).isEqualTo("[#(true) 0]");
        assertThat(whileOpen(interpreter, "alert " + LONG_MESSAGE,
                "reduce [opened/size/y > 300 opened/size/y < 420 length? faces-of 'scroller]"))
                .isEqualTo("[#(true) #(true) 1]");
    }

    @Test
    @DisplayName("in material, the buttons end 24 from the right edge, in the order they were asked for")
    void materialButtons() {
        assertThat(whileOpen(interpreterIn(GuiLook.MATERIAL, 1024, 768),
                "request/ask/cancel {Notes} {Delete it?}", """
                        buttons: faces-of 'button
                        reduce [
                            [{Yes} {No} {Cancel}] = map-each button buttons [button/facets/text-body]
                            to integer! round opened/size/x - right-edge last buttons
                        ]""")).isEqualTo("[#(true) 24]");
    }

    @Test
    @DisplayName("in material, a long message with three buttons fits a small phone")
    void materialFitsPhone() {
        assertThat(whileOpen(interpreterIn(GuiLook.MATERIAL, 360, 640),
                "request/ask/cancel {Notes} " + LONG_MESSAGE,
                "reduce [opened/size/x <= 360 opened/size/y <= 640]")).isEqualTo("[#(true) #(true)]");
    }

    @Test
    @DisplayName("in r3-2010, an alert keeps the 2010 GUI's red bar on silver, and its scroller")
    void r3Colours() {
        Interpreter interpreter = interpreterIn(GuiLook.R3_2010, 1024, 768);

        assertThat(whileOpen(interpreter, "alert {Hello, Ada}", "fills")).contains(ALERT_RED).contains(SILVER);
        assertThat(whileOpen(interpreter, "alert {Hello, Ada}", "length? faces-of 'scroller")).isEqualTo("1");
    }
}
