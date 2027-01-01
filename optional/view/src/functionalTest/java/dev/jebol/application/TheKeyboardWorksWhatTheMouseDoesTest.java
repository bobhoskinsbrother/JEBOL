package dev.jebol.application;

import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.domain.host.DeclaredApp;
import dev.jebol.domain.host.GuiLook;
import dev.jebol.domain.host.HeldKeys;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.host.WindowHistory;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.TextMeasurement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class TheKeyboardWorksWhatTheMouseDoesTest {

    private static final int TAB = 9;
    private static final int ENTER = 13;
    private static final int SPACE = 32;
    private static final HeldKeys SHIFT = new HeldKeys(false, true);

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
    private final StringBuilder printed = new StringBuilder();
    private Interpreter interpreter;

    private void start(GuiLook look) {
        interpreter = Interpreter.createOn(AnInterpreter.standardPorts().withScreen(screen), printed::append,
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

    private void deliver() {
        answerTo("loop 4 [wait [gui-event-port 0]]");
    }

    private void type(int codepoint) {
        type(codepoint, HeldKeys.NONE);
    }

    private void type(int codepoint, HeldKeys held) {
        screen.report(ScreenEventType.KEY, new ScreenEventDetail.Typed(codepoint, held));
        deliver();
    }

    private void press(String... names) {
        for (String name : names) {
            screen.report(ScreenEventType.CONTROL, new ScreenEventDetail.NamedKey(name, HeldKeys.NONE));
            deliver();
        }
    }

    private void tab(String... expected) {
        for (String each : expected) {
            type(TAB);
            assertThat(answerTo("who")).isEqualTo(each);
        }
    }

    private void tabBack(String... expected) {
        for (String each : expected) {
            type(TAB, SHIFT);
            assertThat(answerTo("who")).isEqualTo(each);
        }
    }

    private void click(String name) {
        int[] middle = Arrays.stream(answerTo("""
                middle: func [gob /local at] [
                    at: gob/size / 2
                    while [gob/parent <> system/view/screen-gob] [at: at + gob/offset gob: gob/parent]
                    at + gob/offset
                ]
                place: middle select named '%s 'gob
                to tag! rejoin [to integer! place/x " " to integer! place/y]""".replace("%s", name))
                .replaceAll("[<>]", "").split(" ")).mapToInt(Integer::parseInt).toArray();
        screen.report(ScreenEventType.DOWN, new ScreenEventDetail.At(middle[0], middle[1]));
        screen.report(ScreenEventType.UP, new ScreenEventDetail.At(middle[0], middle[1]));
        deliver();
    }

    private String outlined() {
        return answerTo("any [all [guie/keys/outlined guie/keys/outline/parent guie/keys/outlined/name] 'nothing]");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("with the keys nowhere Tab starts at the first and Shift with Tab at the last")
    void startsAtAnEnd(GuiLook look) {
        start(look);
        answerTo("w: view/no-wait [text {x} one: field two: button {Go}]");

        tab("one");
        answerTo("unfocus");
        tabBack("two");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("Tab stops at all that can be worked, and not at texts, scroll bars or a picture that does nothing")
    void stopsAtAllThatCanBeWorked(GuiLook look) {
        start(look);
        answerTo("""
                w: view/no-wait [
                    title "x" label "x"
                    b: button "x" t: toggle "x" c: check "x" s: switch "x" o: outline-button "x"
                    l: slider d: drop-down ["x" "y"] r: tab-bar ["x" "y"]
                    sensor 20x20 p: sensor 20x20 do [print 1]
                    text-list ["x" "y"]
                ]""");

        tab("b", "t", "c", "s", "o", "l", "d", "r", "p", "text-list-box", "b");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a style made from a clicker is a stop, unless it or the face says it is none")
    void stopsAtMadeStyles(GuiLook look) {
        start(look);
        answerTo("""
                load-gui
                stylize [link: clicker [facets: [size: 60x20]] eye: clicker [facets: [size: 20x20 tab-stop: false]]]
                w: view/no-wait [
                    one: link eye two: link options [tab-stop: false]
                    group [three: field] options [tab-stop: false] four: link
                ]""");

        tab("one", "four", "one");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a script takes a face out of the order while the window is open, and puts it back")
    void changesAStopWhileItRuns(GuiLook look) {
        start(look);
        answerTo("""
                w: view/no-wait [one: button "1" two: button "2" three: button "3"]
                middle-one: named 'two
                set-facet middle-one 'tab-stop false""");
        tab("one", "three", "one");

        answerTo("set-facet middle-one 'tab-stop true");

        tab("two", "three");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "set-facet one 'size 50x50 get-facet one 'size | 50x50",
            "set-facet one 'mine false get-facet one 'mine | #(false)",
            "set-facet one 'mine true set-facet one 'mine false get-facet one 'mine | #(false)",
            "set-facet one 'mine true set-facet one 'mine false get-facet one [mine] mine | #(false)",
            "set-facet one 'mine true set-facet one 'mine none get-facet one 'mine | _",
            "get-facet one 'nobodys | _",
            "equal? get-facet one 'text-style select select style-of one 'facets 'text-style | #(true)",
            "set-facet one 'text-style false get-facet one 'text-style | #(false)"})
    @DisplayName("a facet of a face is what it was set to, false included, and its style's while it has none")
    void keepsAFacetThatIsFalse(String asked, String given) {
        start(GuiLook.values()[0]);
        answerTo("w: view/no-wait [only: button {1}] mine: none");
        answerTo("one: named 'only");

        assertThat(answerTo(asked)).isEqualTo(given);
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("tab-order says which go first, wherever they are, and the others follow as they are written")
    void followsTheOrderGiven(GuiLook look) {
        start(look);
        answerTo("""
                w: view/no-wait [
                    tab-order [address pass enter create]
                    other: button "x"
                    address: field
                    group 2 [pass: password-field eye: button "x"]
                    create: button "Create" enter: button "Sign in"
                ]""");

        tab("address", "pass", "enter", "create", "other", "eye", "address");
        tabBack("eye", "other", "create");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a group has an order of its own, and one that is named takes all it holds with it")
    void ordersGroups(GuiLook look) {
        start(look);
        answerTo("""
                w: view/no-wait [
                    tab-order [both]
                    one: field
                    both: group [tab-order [three] two: field three: field]
                ]""");

        tab("three", "two", "one", "three");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a tab-order that names no face says which")
    void refusesAnUnknownName(GuiLook look) {
        start(look);

        answerTo("view/no-wait [tab-order [one nine] one: field]");

        assertThat(printed.toString()).contains("GUI ERROR: tab-order names a face that is not in its layout: nine");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("Space and Enter press a button, and Space alone changes a check, a toggle and a switch")
    void presses(GuiLook look) {
        start(look);
        answerTo("""
                done: copy []
                w: view/no-wait [
                    b: button "x" do [append done 'b]
                    c: check "x" do [append/only done value]
                    t: toggle "x" do [append/only done value]
                    s: switch "x" do [append/only done value]
                ]""");

        tab("b");
        type(SPACE);
        type(ENTER);
        for (String each : List.of("c", "t", "s")) {
            tab(each);
            type(SPACE);
            type(ENTER);
        }
        type(SPACE);

        assertThat(answerTo("done")).isEqualTo("[b b #(true) #(true) #(true) #(false)]");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("radios are one stop, the chosen one, and the arrows choose among them and go round")
    void choosesAmongRadios(GuiLook look) {
        start(look);
        answerTo("""
                done: copy []
                w: view/no-wait [
                    one: field
                    group [
                        a: radio "a" do [append done 'a] b: radio "b" do [append done 'b] c: radio "c" do [append done 'c]
                    ]
                    two: field
                ]""");

        tab("one", "a", "two");
        tabBack("a");
        press("down", "right", "right", "up");
        assertThat(answerTo("who")).isEqualTo("c");
        assertThat(answerTo("done")).isEqualTo("[b c a c]");
        assertThat(answerTo("reduce [get-face named 'a get-face named 'b get-face named 'c]"))
                .isEqualTo("[#(false) #(false) #(true)]");
        tab("two");
        tabBack("c", "one");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("the arrows, Page Up and Down, Home and End move a slider, and no further than its ends")
    void movesASlider(GuiLook look) {
        start(look);
        answerTo("""
                done: 0
                w: view/no-wait [l: slider do [done: done + 1]]
                at: does [round/to to decimal! get-face named 'l 0.01]""");
        tab("l");

        press("right", "up", "page-up");
        assertThat(answerTo("at")).isEqualTo("0.12");
        press("left", "down", "page-down", "left");
        assertThat(answerTo("at")).isEqualTo("0.0");
        press("end", "right");
        assertThat(answerTo("at")).isEqualTo("1.0");
        press("home");
        assertThat(answerTo("at")).isEqualTo("0.0");
        type(SPACE);
        assertThat(answerTo("at")).isEqualTo("0.0");
        assertThat(answerTo("done")).isEqualTo("8");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("the arrows choose a tab and a drop-down's text, which Space opens, and Tab closes")
    void choosesATextByArrow(GuiLook look) {
        start(look);
        answerTo("""
                done: copy []
                w: view/no-wait [
                    r: tab-bar ["x" "y" "z"] do [append done value]
                    d: drop-down ["x" "y" "z"] do [append done value]
                ]""");

        tab("r");
        press("left", "right", "end", "right", "home");
        assertThat(answerTo("done")).isEqualTo("[2 3 1]");
        tab("d");
        press("up", "down", "end", "down");
        assertThat(answerTo("done")).isEqualTo("[2 3 1 2 3]");
        type(SPACE);
        assertThat(answerTo("same? guie/controls/menu/face named 'd")).isEqualTo("#(true)");
        press("up");
        type(ENTER);
        assertThat(answerTo("done")).isEqualTo("[2 3 1 2 3 2]");
        type(ENTER);
        tab("r");
        assertThat(answerTo("guie/controls/menu/face")).isEqualTo("_");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("the arrows choose a list's row, mark it and bring it into view")
    void choosesARow(GuiLook look) {
        start(look);
        answerTo("""
                done: copy []
                rows: collect [repeat n 100 [keep form n]]
                w: view/no-wait [l: text-list rows do [append done value]]
                is-seen: func [n /local box top] [
                    box: guie/focal-face
                    top: n - 1 * box/facets/row-size/y + 2 + box/gob/1/offset/y
                    true? all [top >= 0 (top + box/facets/row-size/y) <= (box/gob/size/y + 2)]
                ]""");
        tab("text-list-box");

        press("down", "down", "up", "up", "end", "down");

        assertThat(answerTo("done")).isEqualTo("[1 2 1 100]");
        assertThat(answerTo("guie/focal-face/state/selected")).isEqualTo("[100]");
        assertThat(answerTo("reduce [is-seen 100 is-seen 1]")).isEqualTo("[#(true) #(false)]");
        press("home");
        assertThat(answerTo("reduce [is-seen 100 is-seen 1]")).isEqualTo("[#(false) #(true)]");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a row that a script chooses is marked, and the arrows go on from it")
    void goesOnFromAScriptsRow(GuiLook look) {
        start(look);
        answerTo("""
                w: view/no-wait [l: text-list ["a" "b" "c" "d"]]
                rows: first select named 'l 'faces
                set-face rows 2""");

        assertThat(answerTo("rows/state/selected")).isEqualTo("[2]");
        tab("text-list-box");
        press("down");
        assertThat(answerTo("rows/state/selected")).isEqualTo("[3]");
        answerTo("set-face rows 9");
        assertThat(answerTo("rows/state/selected")).isEqualTo("[]");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("what Tab or the app gives the keys is outlined, a field and what is clicked are not")
    void outlinesWhatHasTheKeys(GuiLook look) {
        start(look);
        answerTo("w: view/no-wait [one: field b: button {x} c: check {y}]");

        tab("one");
        assertThat(outlined()).isEqualTo("nothing");
        tab("b");
        assertThat(outlined()).isEqualTo("b");
        assertThat(answerTo("""
                of-face: select named 'b 'gob
                line: guie/keys/outline
                all [
                    same? line/parent of-face/parent
                    line/offset = (of-face/offset - 4x4)
                    line/size = (of-face/size + 8x8)
                ]""")).isEqualTo("#(true)");
        answerTo("set-face named 'b {z} draw-face named 'b");
        assertThat(outlined()).isEqualTo("b");
        tab("c");
        assertThat(outlined()).isEqualTo("c");
        click("b");
        assertThat(answerTo("who")).isEqualTo("b");
        assertThat(outlined()).isEqualTo("nothing");
        answerTo("focus named 'c");
        assertThat(outlined()).isEqualTo("c");
        answerTo("unfocus");
        assertThat(outlined()).isEqualTo("nothing");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a button clicked leaves the keys in the field, and a slider takes them")
    void leavesTheKeysInAField(GuiLook look) {
        start(look);
        answerTo("""
                done: 0
                w: view/no-wait [one: field b: button "x" do [done: done + 1] l: slider]
                focus named 'one""");

        click("b");
        type('a');
        assertThat(answerTo("to tag! get-face named 'one")).isEqualTo("<a>");
        assertThat(answerTo("done")).isEqualTo("1");
        click("l");
        assertThat(answerTo("who")).isEqualTo("l");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("Tab and Enter stay in a panel laid over the window, and come back to the window once it is taken away")
    void staysInThePanelOnTop(GuiLook look) {
        start(look);
        answerTo("""
                w: view/no-wait [one: field two: button "Send" space: drawing 300x300 []]
                over: make-panel 'panel [three: field group [four: field] five: button "Go"] none
                resize-panel over 250x150
                over/gob/offset: 40x120
                append w over/gob
                show w
                focus over/names/three""");

        tab("four");
        tab("five");
        assertThat(outlined()).isEqualTo("five");
        tab("three");
        tabBack("five");

        answerTo("focus over/names/four");
        type(13);
        assertThat(answerTo("who")).isEqualTo("nobody");

        answerTo("focus over/names/three remove find w over/gob show w");
        tab("one");
        tab("two");
        tab("one");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("an area and a group that are given the keys pass them to the first in them that takes some")
    void passesTheKeysOn(GuiLook look) {
        start(look);
        answerTo("w: view/no-wait [one: area 200x60 two: group [text {x} three: button {y} four: field]]");

        answerTo("focus named 'one");
        type('a');
        assertThat(answerTo("to tag! get-face named 'one")).isEqualTo("<a>");

        answerTo("focus named 'two");
        assertThat(answerTo("who")).isEqualTo("three");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a key pressed in a window over another goes to none of the faces behind")
    void staysInItsWindow(GuiLook look) {
        start(look);
        answerTo("""
                behind: view/no-wait [one: field]
                w: behind
                one: named 'one
                focus one
                w: view/no-wait [two: field three: button "x"]""");

        type('a');
        assertThat(answerTo("to tag! get-face one")).isEqualTo("<>");
        tab("two", "three", "two");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a button that opens a window gives the keys to the field that its action says")
    void typesInTheWindowItOpened(GuiLook look) {
        start(look);
        answerTo("""
                w: view/no-wait [
                    b: button "x" do [
                        w: view/no-wait [two: field do [done: get-face named 'two] three: button "y"]
                        focus named 'two
                    ]
                ]
                done: none""");

        click("b");
        type('a');
        type(ENTER);

        assertThat(answerTo("to tag! done")).isEqualTo("<a>");
    }

    @ParameterizedTest(name = "in the look {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a window that is scrolled is scrolled to what Tab goes to")
    void scrollsToWhatHasTheKeys(GuiLook look) {
        start(look);
        answerTo("""
                w: view/no-wait [one: field box 100x900 two: button "x"]
                is-seen: func [name /local gob top] [
                    gob: select named name 'gob
                    top: 0
                    while [gob/parent <> system/view/screen-gob] [top: top + gob/offset/y gob: gob/parent]
                    gob: select named name 'gob
                    true? all [top >= 0 (top + gob/size/y) <= 800]
                ]""");

        tab("one", "two");
        assertThat(answerTo("is-seen 'two")).isEqualTo("#(true)");
        tab("one");
        assertThat(answerTo("is-seen 'one")).isEqualTo("#(true)");
    }
}
