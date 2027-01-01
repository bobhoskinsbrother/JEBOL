package dev.jebol.application;

import dev.jebol.domain.host.HeldKeys;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Lists;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AScreenEventCarriesItsPositionOrKeyFromTheSourceTest {

    private static final String A_WINDOW_AND_A_WATCHER = """
            view/no-wait make gob! [size: 100x100]
            seen: copy []
            handle-events [
                name: 'watcher
                priority: 90
                handler: func [event] [
                    unless event/type = 'close [
                        key: event/key
                        if word? key [key: to word! key]
                        append/only seen reduce [to word! event/type event/offset key]
                    ]
                    event
                ]
            ]
            """;

    private final RecordingScreen screen = RecordingScreen.measure(1024, 768);

    private final Interpreter interpreter = makeAnInterpreterOn(screen);

    private Interpreter makeAnInterpreterOn(RecordingScreen watched) {
        Interpreter made = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(watched),
                OutputPort.discard(),
                Bounds.standard()
                        .grant(HostService.WINDOWS)
                        .withTimeLimit(Duration.ofSeconds(10)));
        made.defineNewWordsIn(A_WINDOW_AND_A_WATCHER);
        made.run(A_WINDOW_AND_A_WATCHER);
        return made;
    }

    private GobValue findTheWindow() {
        return Lists.first(screen.listWhatOpened());
    }

    private String readWhatTheHandlerSawAfter(ScreenEventType kind, ScreenEventDetail detail) {
        screen.actAsTheOperator(kind, findTheWindow(), detail);
        screen.actAsTheOperator(ScreenEventType.CLOSE, findTheWindow());
        interpreter.run("do-events");
        return interpreter.display(interpreter.run("seen"));
    }

    @ParameterizedTest(name = "{0} at {1}x{2} reads event/offset {1}x{2}")
    @CsvSource({
            "DOWN, 10, 20, down",
            "UP, 10, 20, up",
            "MOVE, 10, 20, move",
            "RESIZE, 300, 200, resize",
            "OFFSET, 50, 60, offset",
    })
    @DisplayName("an event with a position or a size reads it back as event/offset")
    @Timeout(20)
    void deliversAPositionAsTheOffset(ScreenEventType kind, int across, int down, String spelt) {
        assertThat(readWhatTheHandlerSawAfter(kind, new ScreenEventDetail.At(across, down)))
                .isEqualTo(String.format("[[%s %dx%d _]]", spelt, across, down));
    }

    @ParameterizedTest(name = "a pointer at {0}x{1} is read back exactly")
    @CsvSource({"0, 0", "1, 1", "32767, 32767"})
    @DisplayName("an offset is read back at the edges of what it can hold")
    @Timeout(20)
    void coversTheEdgesOfAnOffset(int across, int down) {
        assertThat(readWhatTheHandlerSawAfter(ScreenEventType.DOWN, new ScreenEventDetail.At(across, down)))
                .isEqualTo(String.format("[[down %dx%d _]]", across, down));
    }

    @Test
    @DisplayName("a line wheel turn arrives as scroll-line and reads its amount from event/offset's down half")
    @Timeout(20)
    void deliversALineWheelTurnAsTheOffset() {
        assertThat(readWhatTheHandlerSawAfter(ScreenEventType.SCROLL_LINE,
                new ScreenEventDetail.Scrolled(10, 20, -30)))
                .isEqualTo("[[scroll-line 0x-30 _]]");
    }

    @Test
    @DisplayName("a page wheel turn arrives as scroll-page and reads its amount the same way")
    @Timeout(20)
    void deliversAPageWheelTurnAsTheOffset() {
        assertThat(readWhatTheHandlerSawAfter(ScreenEventType.SCROLL_PAGE,
                new ScreenEventDetail.Scrolled(10, 20, -10)))
                .isEqualTo("[[scroll-page 0x-10 _]]");
    }

    @ParameterizedTest(name = "Control {0} and Shift {1} held: event/flags is {2}")
    @CsvSource({"false, false, _", "true, false, [control]", "false, true, [shift]", "true, true, '[control shift]'"})
    @DisplayName("a key's event says whether Control and Shift were held, as R3's host does")
    @Timeout(20)
    void saysWhatWasHeld(boolean control, boolean shift, String flags) {
        HeldKeys held = new HeldKeys(control, shift);
        String watcher = """
                flags-seen: copy []
                handle-events [
                    name: 'flags priority: 90
                    handler: func [event] [if find [key control] event/type [append/only flags-seen event/flags] event]
                ]""";
        interpreter.defineNewWordsIn(watcher);
        interpreter.run(watcher);
        screen.actAsTheOperator(ScreenEventType.KEY, findTheWindow(), new ScreenEventDetail.Typed('a', held));
        screen.actAsTheOperator(ScreenEventType.CONTROL, findTheWindow(), new ScreenEventDetail.NamedKey("left", held));
        screen.actAsTheOperator(ScreenEventType.CLOSE, findTheWindow());
        interpreter.run("do-events");

        assertThat(interpreter.display(interpreter.run("flags-seen")))
                .isEqualTo("[" + flags + " " + flags + "]");
    }

    @Test
    @DisplayName("a typed character arrives as event/key")
    @Timeout(20)
    void deliversATypedCharacterAsTheKey() {
        assertThat(readWhatTheHandlerSawAfter(ScreenEventType.KEY, new ScreenEventDetail.Typed('a')))
                .isEqualTo("""
                        [[key _ #"a"]]""");
    }

    @ParameterizedTest(name = "{0} {1} arrives as the word {2}")
    @CsvSource({
            "CONTROL, control, page-up",
            "CONTROL, control, up",
            "CONTROL, control, page-down",
            "CONTROL_UP, control-up, escape",
            "CONTROL, control, f12",
            "CONTROL, control, begin",
    })
    @DisplayName("a key that types nothing arrives as a control event naming it from the catalogue")
    @Timeout(20)
    void deliversANamedKeyAsItsWord(ScreenEventType kind, String spelt, String name) {
        assertThat(readWhatTheHandlerSawAfter(kind, new ScreenEventDetail.NamedKey(name)))
                .isEqualTo(String.format("[[%s _ %s]]", spelt, name));
    }

    @Test
    @DisplayName("a key the catalogue does not name is reported with no key")
    @Timeout(20)
    void givesAnUnnamedKeyNoKey() {
        assertThat(readWhatTheHandlerSawAfter(ScreenEventType.CONTROL, new ScreenEventDetail.NamedKey("print-screen")))
                .isEqualTo("[[control _ _]]");
    }

    @Test
    @DisplayName("a key event whose number is no character has no key")
    void readsNoKeyFromANumberThatIsNoCharacter() {
        assertThat(interpreter.display(interpreter.run("""
                named: make event! [type: 'key key: 'f12]
                half: make event! [type: 'key code: 55296]
                past: make event! [type: 'key code: 1114112]
                reduce [named/key half/key past/key]""")))
                .isEqualTo("[_ _ _]");
    }

    @Test
    @DisplayName("an event the screen saw nothing more about reads neither offset nor key")
    @Timeout(20)
    void readsNeitherForAnythingElse() {
        assertThat(readWhatTheHandlerSawAfter(ScreenEventType.DOWN, new ScreenEventDetail.NothingMore()))
                .isEqualTo("[[down _ _]]");
    }
}
