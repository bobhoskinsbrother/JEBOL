package dev.jebol.application;

import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.domain.host.DeclaredApp;
import dev.jebol.domain.host.GuiLook;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.WindowHistory;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.TextMeasurement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AFaceGivesWhatItHoldsAndWearsItsColourTest {


    private static final class NobodyLooking implements OneSurfaceScreen.Viewer {

        @Override
        public boolean isConnected() {
            return true;
        }

        @Override
        public TextMeasurement textMeasurement(DefaultFont carried) {
            return carried.measurement();
        }

        @Override
        public void paint(List<DrawingCommand> painting) {
        }
    }

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final OneSurfaceScreen screen =
            OneSurfaceScreen.showTo(new NobodyLooking(), new WindowHistory(), new ClasspathFiles(), now::get);
    private Interpreter interpreter;

    private void start(GuiLook look) {
        interpreter = Interpreter.createOn(AnInterpreter.standardPorts().withScreen(screen), OutputPort.discard(),
                Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(50)));
        interpreter.declareApp(new DeclaredApp(OptionalInt.empty(), look));
        screen.measure(1280, 800);
        answerTo("""
                named: func [name /local found walk] [
                    walk: func [gob] [
                        foreach sub any [gob/pane []] [
                            if all [object? sub/data name = select sub/data 'name] [found: sub/data]
                            walk sub
                        ]
                    ]
                    walk w
                    found
                ]
                who: does [any [all [guie/focal-face any [select guie/focal-face 'name guie/focal-face/style]] 'nobody]]""");
    }

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"toggle", "check", "switch"})
    @DisplayName("a face that is on or off gives its action true or false, and GET-FACE the same")
    void givesFalse(String style) {
        start(GuiLook.MATERIAL);
        answerTo(String.format("""
                given: copy []
                w: view/no-wait [it: %s "on or off" do [append given value]]
                it: named 'it""", style));

        assertThat(answerTo("get-face it")).isEqualTo("#(false)");
        answerTo("loop 2 [do-style it 'on-click make event! [type: 'down offset: 1x1]]");

        assertThat(answerTo("given")).isEqualTo("[#(true) #(false)]");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("GET-FACE/FIELD of a field's hidden says whether its text is hidden")
    void saysWhetherTextIsHidden(GuiLook look) {
        start(look);
        answerTo("""
                w: view/no-wait [pass: password-field "sesame" plain: field "x"]
                pass: named 'pass
                plain: named 'plain
                hidden?: func [face] [get-face/field face 'hidden]""");

        assertThat(answerTo("hidden? pass")).isEqualTo("#(true)");
        assertThat(answerTo("hidden? plain")).isEqualTo("#(false)");
        answerTo("set-face/field pass false 'hidden");
        assertThat(answerTo("hidden? pass")).isEqualTo("#(false)");
        answerTo("set-face/field pass true 'hidden");
        assertThat(answerTo("hidden? pass")).isEqualTo("#(true)");
        assertThat(answerTo("to tag! get-face pass")).isEqualTo("<sesame>");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a text and a label are drawn in the colour they are given, and keep the look's without one")
    void wearsItsColour(GuiLook look) {
        start(look);
        answerTo("""
                w: view/no-wait [
                    one: text "a" 200.0.0
                    two: text "b" options [text-color: 0.200.0]
                    three: label "c" 0.0.200
                    four: text "d"
                    five: label "e"
                ]
                drawn: func [name /local it font] [it: named name font: select it/gob/text 'font font/color]
                plain: func [name /local style] [style: face-font? named name style/font/color]""");

        assertThat(answerTo("drawn 'one")).isEqualTo("200.0.0");
        assertThat(answerTo("drawn 'two")).isEqualTo("0.200.0");
        assertThat(answerTo("drawn 'three")).isEqualTo("0.0.200");
        assertThat(answerTo("(drawn 'four) = plain 'four")).isEqualTo("#(true)");
        assertThat(answerTo("(drawn 'five) = plain 'five")).isEqualTo("#(true)");
        assertThat(answerTo("find [200.0.0 0.200.0 0.0.200] drawn 'four")).isEqualTo("_");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a line of text is high enough for its letters, those that hang below the line too")
    void hasRoomForItsLetters(GuiLook look) {
        start(look);
        answerTo("""
                rounding: 1
                needed: func [
                    "How far down a line of a face's text goes"
                    face /local style
                ] [
                    style: face-font? face
                    style/font/offset/y + second size-text make gob! compose/only [
                        size: 2000x200 text: (reduce ['font style/font 'para style/para "Ag"])
                    ]
                ]
                styles: copy []
                cut: copy []
                walk: func [gob] [
                    foreach sub any [gob/pane []] [
                        if all [object? sub/data get-facet sub/data 'text-style not find styles sub/data/style] [
                            append styles sub/data/style
                            if (needed sub/data) > (sub/size/y + rounding) [append cut sub/data/style]
                        ]
                        walk sub
                    ]
                ]
                w: view/no-wait [
                    text "Settings" title "Settings" label "Settings" head-bar "Settings"
                    button "Settings" toggle "Settings" check "Settings" radio "Settings" switch "Settings"
                    status-text "Settings"
                ]
                walk w""");
        answerTo("if select guie/styles 'dialog-title [w: view/no-wait [dialog-title {Settings}] walk w]");

        assertThat(answerTo("exclude [text title label head-bar button toggle check radio switch status-text] styles"))
                .isEqualTo("[]");
        assertThat(answerTo("cut")).isEqualTo("[]");
    }
}
