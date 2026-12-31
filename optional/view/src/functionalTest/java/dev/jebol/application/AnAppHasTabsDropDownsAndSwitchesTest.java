package dev.jebol.application;

import dev.jebol.domain.host.ColourScheme;
import dev.jebol.domain.host.DeclaredApp;
import dev.jebol.domain.host.GuiLook;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.value.Lists;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.Collections;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AnAppHasTabsDropDownsAndSwitchesTest {

    private static final int SEED = 0x0078D7;
    private static final String TRUE = "#(true)";
    private static final String FALSE = "#(false)";
    private static final String PRIMARY = "59.96.143";
    private static final String ON_PRIMARY = "255.255.255";
    private static final String ON_SURFACE_VARIANT = "67.71.78";
    private static final String OUTLINE = "115.119.127";
    private static final String SECONDARY_CONTAINER = "216.227.248";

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
            place-of: func [face at /local reached] [
                reached: map-gob-offset/reverse face/gob at
                reached/2
            ]
            in-window: func [face at /local gob] [
                gob: face/gob
                while [gob/parent <> system/view/screen-gob] [
                    at: at + gob/offset
                    gob: gob/parent
                ]
                at
            ]
            send: func [type at] [
                gui-event-port/awake make event! compose [type: (to lit-word! type) window: (w) offset: (at)]
            ]
            press: func [face at] [send 'down in-window face at  send 'up in-window face at]
            tab-middle: func [face n /local tab] [
                tab: pick guie/controls/tab-places face n
                as-pair tab/1 + tab/2 / 2 20
            ]
            press-row: func [n /local at] [
                at: guie/controls/menu/row-middle n
                send 'down at
                send 'up at
            ]
            menu-open?: does [true? guie/controls/menu/face]
            colours-in: func [draw /local found] [
                found: copy []
                foreach part draw [
                    case [
                        tuple? :part [append found part]
                        block? :part [append found colours-in part]
                        all [object? :part in part 'color] [append found part/color]
                    ]
                ]
                found
            ]
            after: func [face word /local at] [all [at: find face/gob/draw word  second at]]
            told: copy []""";

    private final RecordingScreen screen = RecordingScreen.measure(1024, 768);
    private Interpreter interpreter;

    private void pressKeys(int times, String named) {
        for (int pressed = 0; pressed < times; pressed++) {
            screen.actAsTheOperator(ScreenEventType.CONTROL, Lists.first(screen.listWhatOpened()),
                    new ScreenEventDetail.NamedKey(named));
        }
        takeEvents(times);
    }

    private void type(int codepoint) {
        screen.actAsTheOperator(ScreenEventType.KEY, Lists.first(screen.listWhatOpened()),
                new ScreenEventDetail.Typed(codepoint));
        takeEvents(1);
    }

    private void takeEvents(int count) {
        answerTo(interpreter, "loop " + (count + 2) + " [wait [gui-event-port 0]]");
    }

    private static Interpreter interpreterIn(GuiLook look, ColourScheme system) {
        return interpreterIn(RecordingScreen.measure(1024, 768), look, system);
    }

    private static Interpreter interpreterIn(RecordingScreen screen, GuiLook look, ColourScheme system) {
        screen.turn(system);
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

    private String viewing(String layout, String question) {
        return answerTo(interpreter, "w: view/no-wait " + layout + "\n" + question);
    }

    @BeforeEach
    void start() {
        interpreter = interpreterIn(screen, GuiLook.MATERIAL, ColourScheme.LIGHT);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(GuiLook.class)
    @DisplayName("every look has every one of the controls")
    void everyLookHasThem(GuiLook look) {
        Interpreter looking = interpreterIn(look, ColourScheme.DARK);

        assertThat(answerTo(looking, """
                w: view/no-wait [
                    t: tab-bar ["One" "Two"]
                    d: drop-down ["Here" "There"]
                    s: switch "On"
                    o: outline-button "Stop"
                    f: compact-list ["a.reb" "b.reb"]
                    c: code-list [[keyword "if" plain " x"] "plain row"]
                    i: status-text "Idle"
                ]
                collect [foreach name [t d s o f c i] [
                    face: face-named w name
                    keep all [face positive? face/gob/size/x positive? face/gob/size/y]
                ]]"""))
                .isEqualTo("[" + String.join(" ", Collections.nCopies(7, TRUE)) + "]");
    }

    @Nested
    @DisplayName("a tab-bar")
    class Tabs {

        private static final String THREE = """
                [t: tab-bar ["Start" "Code" "Package"] do [append told value]]""";

        @Test
        @DisplayName("starts at its first tab, and has done nothing")
        void startsAtTheFirst() {
            assertThat(viewing(THREE, "reduce [get-face face-named w 't told]")).isEqualTo("[1 []]");
        }

        @Test
        @DisplayName("chooses the tab pressed and does its action, once, and nothing for the one already chosen")
        void aPressChooses() {
            assertThat(viewing(THREE, """
                    f: face-named w 't
                    press f tab-middle f 3
                    press f tab-middle f 3
                    press f tab-middle f 2
                    reduce [get-face f told]""")).isEqualTo("[2 [3 2]]");
        }

        @Test
        @DisplayName("does nothing for a press to the right of its last tab")
        void aPressBesideItsTabs() {
            assertThat(viewing(THREE, """
                    f: face-named w 't
                    last-one: pick guie/controls/tab-places f 3
                    press f as-pair last-one/2 + 5 20
                    reduce [get-face f told]""")).isEqualTo("[1 []]");
        }

        @Test
        @DisplayName("is set by a script without doing its action, and a number it has no tab for changes nothing")
        void aScriptChooses() {
            assertThat(viewing(THREE, """
                    f: face-named w 't
                    set-face f 2
                    set-face f 9
                    set-face f 0
                    reduce [get-face f told]""")).isEqualTo("[2 []]");
        }

        @Test
        @DisplayName("takes other texts, and is at the first when the number is past their end")
        void otherTexts() {
            assertThat(viewing(THREE, """
                    f: face-named w 't
                    set-face f 3
                    set-face/field f ["Files" "Changes (4)"] 'list
                    reduce [get-face f length? guie/controls/tab-places f]""")).isEqualTo("[1 2]");
        }

        @Test
        @DisplayName("is 48 high, its chosen label primary and the others on-surface-variant")
        void isMaterials() {
            assertThat(viewing(THREE, String.format("""
                    f: face-named w 't
                    colours: colours-in f/gob/draw
                    reduce [
                        f/gob/size/y
                        true? find colours %s
                        true? find colours %s
                    ]""", PRIMARY, ON_SURFACE_VARIANT))).isEqualTo("[48.0 " + TRUE + " " + TRUE + "]");
        }

        @Test
        @DisplayName("narrower than its tabs would like, keeps every tab inside it, in order, none over another")
        void narrow() {
            assertThat(viewing("""
                    [t: tab-bar ["Start" "Build with AI" "Code & debug" "Package"]]""", """
                    f: face-named w 't
                    wide: f/gob/size/x
                    do-style f 'on-resize as-pair 310 48
                    places: guie/controls/tab-places f
                    end: 0
                    in-order: true
                    foreach place places [
                        if place/1 < end [in-order: false]
                        end: place/2
                    ]
                    reduce [wide > 310 in-order end <= 310]"""))
                    .isEqualTo("[" + TRUE + " " + TRUE + " " + TRUE + "]");
        }
    }

    @Nested
    @DisplayName("a drop-down")
    class DropDowns {

        private static final String PLACES = """
                [d: drop-down ["A window" "A browser" "A device"] do [append told value]  pad  go: button "Go" do [append told 'go]]""";

        @Test
        @DisplayName("shows its first text, and opens its menu when pressed")
        void opens() {
            assertThat(viewing(PLACES, """
                    f: face-named w 'd
                    before: menu-open?
                    press f 20x20
                    reduce [get-face f f/facets/text-body before menu-open? told]"""))
                    .isEqualTo("[1 \"A window\" " + FALSE + " " + TRUE + " []]");
        }

        @Test
        @DisplayName("chooses the row pressed, says it, does its action and closes")
        void choosesARow() {
            assertThat(viewing(PLACES, """
                    f: face-named w 'd
                    press f 20x20
                    press-row 3
                    reduce [get-face f f/facets/text-body menu-open? told]"""))
                    .isEqualTo("[3 \"A device\" " + FALSE + " [3]]");
        }

        @Test
        @DisplayName("choosing the row already chosen closes it and does nothing")
        void choosesTheSame() {
            assertThat(viewing(PLACES, """
                    press face-named w 'd 20x20
                    press-row 1
                    reduce [menu-open? told]""")).isEqualTo("[" + FALSE + " []]");
        }

        @Test
        @DisplayName("a press outside the menu closes it and presses nothing else")
        void aPressOutside() {
            assertThat(viewing(PLACES, """
                    go: face-named w 'go
                    press face-named w 'd 20x20
                    send 'down w/size - 2x2
                    send 'up in-window go 10x10
                    first-press: reduce [menu-open? copy told]
                    press go 10x10
                    reduce [first-press told]""")).isEqualTo("[[" + FALSE + " []] [go]]");
        }

        @Test
        @DisplayName("the arrow keys move along the rows and stop at each end, enter chooses, and escape chooses nothing")
        void byKeys() {
            viewing(PLACES, "f: face-named w 'd  press f 20x20");
            pressKeys(5, "down");
            pressKeys(1, "up");
            type('\r');
            assertThat(answerTo(interpreter, "reduce [get-face f menu-open? told]"))
                    .isEqualTo("[2 " + FALSE + " [2]]");

            answerTo(interpreter, "press f 20x20");
            pressKeys(1, "down");
            type('\u001b');
            assertThat(answerTo(interpreter, "reduce [get-face f menu-open? told]"))
                    .isEqualTo("[2 " + FALSE + " [2]]");
        }

        @Test
        @DisplayName("its menu is taken from the window when it closes")
        void leavesNothingBehind() {
            assertThat(viewing(PLACES, """
                    count: length? w
                    press face-named w 'd 20x20
                    opened: length? w
                    press-row 2
                    reduce [opened - count (length? w) - count]""")).isEqualTo("[1 0]");
        }

        @Test
        @DisplayName("its menu closes when the window changes size")
        void theWindowIsResized() {
            assertThat(viewing(PLACES, """
                    press face-named w 'd 20x20
                    send 'resize w/size
                    menu-open?""")).isEqualTo(FALSE);
        }

        @Test
        @DisplayName("its menu stays inside the window, however long and however low the face is")
        void staysInside() {
            assertThat(viewing("""
                    [box 300x200  d: drop-down ["1" "2" "3" "4" "5" "6" "7" "8" "9" "10" "11" "12" "13" "14" "15" "16" "17" "18" "19" "20"]]""", """
                    press face-named w 'd 20x20
                    m: guie/controls/menu/gob
                    reduce [
                        m/offset/x >= 0
                        m/offset/y >= 0
                        (m/offset/x + m/size/x) <= w/size/x
                        (m/offset/y + m/size/y) <= w/size/y
                    ]""")).isEqualTo("[" + TRUE + " " + TRUE + " " + TRUE + " " + TRUE + "]");
        }

        @Test
        @DisplayName("a menu longer than its window is scrolled to the row the keys reach")
        void scrollsToTheRow() {
            viewing("""
                    [box 300x100  d: drop-down ["1" "2" "3" "4" "5" "6" "7" "8" "9" "10" "11" "12" "13" "14" "15" "16" "17" "18" "19" "20"]]""", """
                    f: face-named w 'd
                    press f 20x20""");
            pressKeys(19, "down");

            assertThat(answerTo(interpreter, """
                    m: guie/controls/menu/gob
                    at: guie/controls/menu/row-middle 20
                    seen: all [at/y > m/offset/y  at/y < (m/offset/y + m/size/y)]
                    press-row 20
                    reduce [true? seen get-face f]""")).isEqualTo("[" + TRUE + " 20]");
        }

        @Test
        @DisplayName("is set by a script without doing its action, takes other texts, and says none when it has none")
        void aScriptChooses() {
            assertThat(viewing(PLACES, """
                    f: face-named w 'd
                    set-face f 3
                    set-face f 7
                    chosen: reduce [get-face f f/facets/text-body]
                    set-face/field f ["Phone"] 'list
                    replaced: reduce [get-face f f/facets/text-body]
                    set-face/field f [] 'list
                    press f 20x20
                    reduce [chosen replaced f/facets/text-body menu-open? told]"""))
                    .isEqualTo("[[3 \"A device\"] [1 \"Phone\"] \"\" " + FALSE + " []]");
        }

        @Test
        @DisplayName("is 40 high and outlined in outline, and its menu's chosen row is secondary-container")
        void isMaterials() {
            assertThat(viewing(PLACES, String.format("""
                    f: face-named w 'd
                    edge: after f 'pen
                    press f 20x20
                    reduce [
                        f/gob/size/y
                        edge
                        true? find colours-in guie/controls/menu/rows/draw %s
                    ]""", SECONDARY_CONTAINER))).isEqualTo("[40.0 " + OUTLINE + " " + TRUE + "]");
        }
    }

    @Nested
    @DisplayName("a switch, an outline-button and a status-text")
    class TheSmallerOnes {

        @Test
        @DisplayName("a switch turns on and off as it is pressed, and does its action each time")
        void aSwitch() {
            assertThat(viewing("[s: switch {Allow AI} do [append told true? value]]", """
                    f: face-named w 's
                    before: true? get-face f
                    press f 10x10
                    press f 10x10
                    reduce [before told]""")).isEqualTo("[" + FALSE + " [" + TRUE + " " + FALSE + "]]");
        }

        @Test
        @DisplayName("a switch that is on has a primary track and an on-primary handle, and one that is off neither")
        void aSwitchsColours() {
            assertThat(viewing("[s: switch {Allow AI}]", String.format("""
                    f: face-named w 's
                    has-both: does [colours: colours-in f/gob/draw  true? all [find colours %1$s find colours %2$s]]
                    off: has-both
                    set-face f true
                    draw-face f
                    reduce [off has-both]""", PRIMARY, ON_PRIMARY)))
                    .isEqualTo("[" + FALSE + " " + TRUE + "]");
        }

        @Test
        @DisplayName("an outline-button is outlined, its label primary, and does its action once a press")
        void anOutlineButton() {
            assertThat(viewing("[o: outline-button {Stop} do [append told 'stopped]]", """
                    f: face-named w 'o
                    press f 10x10
                    text: select f/gob/draw 'text
                    font: select text 'font
                    reduce [after f 'pen  font/color  f/gob/size/y  told]"""))
                    .isEqualTo("[" + OUTLINE + " " + PRIMARY + " 40.0 [stopped]]");
        }

        @Test
        @DisplayName("a status-text says what it is set to, and each tone has a colour of its own for its dot")
        void aStatus() {
            assertThat(viewing("[s: status-text {Idle}]", """
                    f: face-named w 's
                    idle: after f 'fill-pen
                    dots: collect [foreach tone [idle good busy bad] [
                        set-face/field f tone 'tone
                        keep after f 'fill-pen
                    ]]
                    set-face f "Running"
                    reduce [idle = first dots  length? unique dots  get-face f]"""))
                    .isEqualTo("[" + TRUE + " 4 \"Running\"]");
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a text, a title and a label show what SET-FACE gives them, and GET-FACE returns it")
    void aTextIsSet(GuiLook look) {
        assertThat(answerTo(interpreterIn(look, ColourScheme.LIGHT), """
                w: view/no-wait [t: text {Old} h: title {Old} l: label {Old}]
                collect [foreach name [t h l] [
                    f: face-named w name
                    set-face f "New"
                    said: mold f/gob/text
                    keep reduce [true? find said {"New"}  none? find said {"Old"}  get-face f]
                ]]"""))
                .isEqualTo(String.format("""
                        [%1$s %1$s "New" %1$s %1$s "New" %1$s %1$s "New"]""", TRUE));
    }

    @Test
    @DisplayName("a label, a check and a status sit level with the middle of the control beside them, and at the first line of an area")
    void aLabelIsLevelWithItsControl() {
        assertThat(viewing("""
                [group 3 [
                    a: label "Name" b: field  c: check "Daily"
                    d: label "In" e: drop-down ["Here"]  f: status-text "Idle"
                    g: label "Notes" h: area 300x200 "" pad
                ]]""", """
                middle: func [name /local face] [face: face-named w name  face/gob/offset/y + (face/gob/size/y / 2)]
                notes: face-named w 'h
                reduce [
                    equal? middle 'a middle 'b
                    equal? middle 'c middle 'b
                    equal? middle 'd middle 'e
                    equal? middle 'f middle 'e
                    (middle 'g) - notes/gob/offset/y
                ]""")).isEqualTo("[" + TRUE + " " + TRUE + " " + TRUE + " " + TRUE + " 28.0]");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = GuiLook.class, names = {"MATERIAL", "R3_2010"})
    @DisplayName("a list as wide as its window ends at the window's margin, its scroll bar inside it")
    void aListStaysInItsPlace(GuiLook look) {
        assertThat(answerTo(interpreterIn(look, ColourScheme.LIGHT), """
                w: view/no-wait [group 2 [a: compact-list ["x" "y"]  b: code-list ["x" "y"]]]
                do-style w/data 'on-resize 900x500
                b: face-named w 'b
                bar: second b/faces
                right: first in-window b b/gob/size
                reduce [
                    right <= (900 - first get-facet w/1/data 'margin)
                    (bar/gob/offset/x + bar/gob/size/x) <= (b/gob/size/x + 0.01)
                ]""")).isEqualTo("[" + TRUE + " " + TRUE + "]");
    }

    @Nested
    @DisplayName("a list of two thousand rows")
    class LongList {

        private static final String OPEN = """
                rows: collect [repeat n 2000 [keep join "row " n]]
                w: view/no-wait compose/only [c: %s (rows) do [append told value]]
                f: face-named w 'c
                box: f/faces/1
                high: box/facets/row-size/y
                scroll: func [place] [set-face f/faces/2 place  do-face f/faces/2]
                drawn: func [/local at] [
                    at: box/gob/pane/1/draw
                    collect [
                        while [at: find at 'translate] [
                            keep/only reduce [at/2/y  last select at 'text  at/4]
                            at: next at
                        ]
                    ]
                ]
                in-view: func [/local top end] [
                    top: negate box/gob/pane/1/offset/y
                    end: top + box/gob/size/y
                    collect [
                        foreach row drawn [if all [row/1 + high > top  row/1 < end] [keep row/2]]
                    ]
                ]
                fills?: does [(high * length? in-view) >= (box/gob/size/y - 4)]
                fill-of: func [text] [foreach row drawn [if text = row/2 [return row/3]] none]
                """;

        private String asking(String style, String question) {
            return answerTo(interpreter, String.format(OPEN, style) + question);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"text-list", "compact-list", "code-list"})
        @DisplayName("draws the rows in view and a few beside them, wherever it is scrolled to, and reaches its last row")
        void drawsWhatIsInView(String style) {
            assertThat(asking(style, """
                    collect [
                        foreach place [0% 25% 50% 99.9% 100% 10% 0%] [
                            scroll place
                            unless all [fills?  100 > length? drawn] [keep place]
                        ]
                        scroll 100%
                        keep last in-view
                        scroll 0%
                        keep first in-view
                    ]""")).isEqualTo("""
                    ["row 2000" "row 1"]""");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"text-list", "compact-list", "code-list"})
        @DisplayName("is filled at every step of a wheel")
        void isFilledAtEachStep(String style) {
            assertThat(asking(style, """
                    unfilled: 0
                    loop 60 [
                        do-style box 'on-scroll-event make object! [type: 'scroll-line offset: 0x-3]
                        unless fills? [++ unfilled]
                    ]
                    reduce [unfilled  "row 1" <> first in-view]""")).isEqualTo("[0 " + TRUE + "]");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"text-list", "compact-list", "code-list"})
        @DisplayName("gives the row pressed where it is scrolled to, and still marks it after it has been out of view")
        void choosesWhereItIsScrolled(String style) {
            assertThat(asking(style, """
                    scroll 50%
                    pressed: pick in-view 2
                    press box as-pair 20 (high * 1.5) - remainder negate box/gob/pane/1/offset/y high
                    chosen: pick rows last told
                    marked: fill-of chosen
                    scroll 0%
                    gone: fill-of chosen
                    scroll 50%
                    reduce [
                        chosen = pressed
                        marked = get-facet box 'mark-color
                        gone
                        marked = fill-of chosen
                    ]""")).isEqualTo("[" + TRUE + " " + TRUE + " _ " + TRUE + "]");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"text-list", "compact-list", "code-list"})
        @DisplayName("gives the last row when it is pressed, further down than an event's place can say")
        void choosesItsLastRow(String style) {
            assertThat(asking(style, """
                    scroll 100%
                    press box as-pair 20 box/gob/size/y - 10
                    told""")).isEqualTo("[2000]");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"text-list", "compact-list", "code-list"})
        @DisplayName("shows the few rows it is given while it is scrolled down")
        void showsAShorterListAfterScrolling(String style) {
            assertThat(asking(style, """
                    scroll 50%
                    set-face/field f ["one" "two"] 'list
                    in-view""")).isEqualTo("""
                    ["one" "two"]""");
        }
    }

    @Nested
    @DisplayName("a list of code")
    class Code {

        @Test
        @DisplayName("COLOUR-SOURCE names what each piece of a line is, and goes on with a string from the line before")
        void coloursALine() {
            assertThat(answerTo(interpreter, """
                    load-gui
                    equal? colour-source {if x [y: "a"] ; why} [[
                        keyword "if" plain " " plain "x" plain " " plain "[" definition "y:" plain " "
                        string {"a"} plain "]" plain " " comment "; why"
                    ]]""")).isEqualTo(TRUE);
            assertThat(answerTo(interpreter, """
                    rows: colour-source ["a: {one" "two} b"]
                    reduce [last pick rows 1  first pick rows 2  second pick rows 2]"""))
                    .isEqualTo("""
                            ["{one" string "two}"]""");
        }

        @Test
        @DisplayName("COLOUR-SOURCE changes no text, in this GUI's own source and in a line that cannot be loaded")
        void changesNoText() {
            assertThat(answerTo(interpreter, """
                    load-gui
                    joined: func [row /local out] [
                        out: copy ""
                        foreach [tone text] row [append out text]
                        out
                    ]
                    lines: split to string! read bundled://jebol-controls.reb #"^/"
                    append lines ["] 12:99:zz {never closed" "%"]
                    rows: colour-source lines
                    same: true
                    repeat n length? lines [unless equal? lines/:n joined rows/:n [same: false]]
                    reduce [same equal? length? lines length? rows]"""))
                    .isEqualTo("[" + TRUE + " " + TRUE + "]");
        }

        @Test
        @DisplayName("a row of kinds is drawn in the look's colours, light and dark each their own, and a string in the plain one")
        void isDrawnInColours() {
            String colours = """
                    w: view/no-wait [c: code-list [[keyword "if" plain " x" comment " ; why"] "else"]]
                    f: face-named w 'c
                    found: colours-in f/faces/1/gob/pane/1/draw
                    palette: get-facet f/faces/1 'palette
                    reduce [
                        true? find found palette/keyword
                        true? find found palette/comment
                        palette/keyword
                    ]""";
            String light = answerTo(interpreter, colours);
            String dark = answerTo(interpreterIn(GuiLook.MATERIAL_DARK, ColourScheme.DARK), colours);

            assertThat(light).startsWith("[" + TRUE + " " + TRUE);
            assertThat(dark).startsWith("[" + TRUE + " " + TRUE).isNotEqualTo(light);
        }

        @Test
        @DisplayName("a code-list and a compact-list give the row pressed, and take other rows from a script")
        void choosesRows() {
            assertThat(viewing("""
                    [c: compact-list ["a.reb" "b.reb" "c.reb"] do [append told value]]""", """
                    f: face-named w 'c
                    high: f/faces/1/facets/row-size/y
                    press f/faces/1 as-pair 20 high * 1.5
                    set-face/field f ["z.reb"] 'list
                    reduce [high told f/faces/1/facets/contents]"""))
                    .isEqualTo("""
                            [36.0 [2] ["z.reb"]]""");
        }
    }
}
