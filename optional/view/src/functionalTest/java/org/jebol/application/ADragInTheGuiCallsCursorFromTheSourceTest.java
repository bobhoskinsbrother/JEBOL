package org.jebol.application;

import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.host.ScreenCursor;
import org.jebol.domain.host.ScreenEventDetail;
import org.jebol.domain.host.ScreenEventType;
import org.jebol.domain.host.SystemCursor;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.Lists;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
@DisplayName("a drag in the 2010 GUI, which calls cursor from its own event handler")
class ADragInTheGuiCallsCursorFromTheSourceTest {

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
            ]""";

    private final RecordingScreen screen = RecordingScreen.measure(1024, 768);

    private String answerFrom(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private Interpreter interpreterHoldingADrag() {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(screen),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(50)));
        answerFrom(interpreter, FACE_FINDER);
        answerFrom(interpreter, """
                window: view/no-wait [pressing: button {Press}]
                pressing: face-named window 'pressing
                middle: (pressing/gob/offset + (pressing/gob/size / 2)) + pressing/gob/parent/offset
                dragged: make gob! [size: 10x10]
                append window dragged
                gui-events/drag: make guie/drag [face: pressing gob: dragged start: 0x0 active: true]""");
        return interpreter;
    }

    private ScreenEventDetail.At middleOfTheButton(Interpreter interpreter) {
        String[] axes = answerFrom(interpreter, "middle").split("x");
        return new ScreenEventDetail.At(
                (int) Math.round(Double.parseDouble(axes[0])),
                (int) Math.round(Double.parseDouble(axes[1])));
    }

    private String operatorActs(Interpreter interpreter, ScreenEventType kind) {
        GobValue window = Lists.first(screen.listWhatOpened());
        screen.actAsTheOperator(kind, window, middleOfTheButton(interpreter));
        return answerFrom(interpreter, """
                set/any 'outcome try [wait [gui-event-port 0]]
                either error? :outcome [mold reduce [outcome/type outcome/id outcome/arg1]] ['fine]""");
    }

    @Test
    @DisplayName("letting go of it puts the arrow back without an error")
    void endsWithoutAnError() {
        Interpreter interpreter = interpreterHoldingADrag();
        assertThat(operatorActs(interpreter, ScreenEventType.UP)).isEqualTo("fine");
        assertThat(answerFrom(interpreter, "none? gui-events/drag")).isEqualTo("#(true)");
        assertThat(screen.listCursorsAskedFor()).last()
                .isEqualTo(new ScreenCursor.FromSystem(SystemCursor.ARROW));
    }

    @Test
    @DisplayName("and every cursor the GUI names is one the system has")
    void namesOnlyCursorsTheSystemHas() {
        Interpreter interpreter = interpreterHoldingADrag();
        assertThat(answerFrom(interpreter, """
                unknown: copy []
                foreach id values-of system-cursors [unless integer? id [append unknown id]]
                foreach id values-of system-cursors [cursor id]
                length? unknown""")).isEqualTo("0");
        assertThat(screen.listCursorsAskedFor()).hasSize(15)
                .allMatch(ScreenCursor.FromSystem.class::isInstance);
    }
}
