package org.jebol.application;

import org.jebol.domain.host.DeclaredApp;
import org.jebol.domain.host.GuiLook;
import org.jebol.domain.host.HostService;
import org.jebol.domain.render.PaintInstruction;
import org.jebol.domain.render.PaintList;
import org.jebol.domain.render.PlacedText;
import org.jebol.domain.render.TextRun;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.ObjectValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.List;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class EachStyleIsDrawnInItsLookTest {

    private static final int SEED = 0x0078D7;
    private static final String PRIMARY = "59.96.143";
    private static final String ON_PRIMARY = "255.255.255";
    private static final String SECONDARY_CONTAINER = "216.227.248";
    private static final String ON_SECONDARY_CONTAINER = "61.71.88";
    private static final String SURFACE = "248.249.255";
    private static final String ON_SURFACE = "25.28.32";
    private static final String SURFACE_VARIANT = "223.226.235";
    private static final String ON_SURFACE_VARIANT = "67.71.78";
    private static final String SURFACE_CONTAINER_LOW = "242.243.250";
    private static final String OUTLINE = "115.119.127";
    private static final String PRIMARY_HOVERED = "75.109.152";
    private static final String PRIMARY_PRESSED = "83.115.156";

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
            drawn: func [face] [face/gob/draw]
            after: func [face word /local at] [all [at: find drawn face word  second at]]
            corner-of: func [face /local at] [all [at: find drawn face 'box  pick at 4]]
            font-of: func [face /local text] [
                text: any [select drawn face 'text  face/gob/text  select face/gob/pane/1 'text]
                select text 'font
            ]
            redrawn: func [face mode] [face/state/mode: mode  draw-face face  after face 'fill-pen]
            gradients-in: func [window /local found walk] [
                found: 0
                walk: func [gob] [
                    foreach sub any [gob/pane []] [
                        if all [block? sub/draw find sub/draw 'grad-pen] [found: found + 1]
                        walk sub
                    ]
                ]
                walk window
                found
            ]""";

    private Interpreter interpreterIn(DeclaredApp app) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(RecordingScreen.measure(1024, 768)),
                text -> {
                },
                Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(50)));
        interpreter.declareApp(app);
        answerTo(interpreter, HELPERS);
        return interpreter;
    }

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Nested
    @DisplayName("in the material look, coloured from the app's seed 0.120.215")
    class InMaterial {

        private final Interpreter interpreter = interpreterIn(
                new DeclaredApp(OptionalInt.of(SEED), GuiLook.MATERIAL));

        private String viewing(String layout, String question) {
            return answerTo(interpreter, "w: view/no-wait " + layout + "\n" + question);
        }

        @Test
        @DisplayName("a button is filled primary, fully rounded and 40 high, its label's width plus 24 at each side")
        void aButton() {
            assertThat(viewing("[go: button {Save}]", """
                    f: face-named w 'go
                    reduce [
                        after f 'fill-pen
                        corner-of f
                        f/gob/size/y
                        f/gob/size/x = (48 + first size-text-face f 2000x100)
                        after f 'pen
                    ]"""))
                    .isEqualTo("[" + PRIMARY + " 20.0 40.0 #(true) _]");
        }

        @Test
        @DisplayName("a button's label is 14 bold in on-primary, with no shadow")
        void aButtonsLabel() {
            assertThat(viewing("[go: button {Save}]", """
                    font: font-of face-named w 'go
                    reduce [font/size font/style font/color font/shadow]"""))
                    .isEqualTo("[14 bold " + ON_PRIMARY + " _]");
        }

        @Test
        @DisplayName("a hovered button lays on-primary over its fill at 8%, a pressed one at 12%, and one at rest has none")
        void aButtonsStates() {
            assertThat(viewing("[go: button {Save}]", """
                    f: face-named w 'go
                    reduce [redrawn f 'over  redrawn f 'down  redrawn f 'up]"""))
                    .isEqualTo("[" + PRIMARY_HOVERED + " " + PRIMARY_PRESSED + " " + PRIMARY + "]");
        }

        @Test
        @DisplayName("a toggle that is off is outlined in outline over surface with a primary label; on, it is secondary-container with no outline")
        void aToggle() {
            assertThat(viewing("[t: toggle {Mute}]", """
                    f: face-named w 't
                    off: reduce [after f 'fill-pen  after f 'pen  after f 'line-width  select font-of f 'color]
                    set-face f true
                    draw-face f
                    on: reduce [after f 'fill-pen  after f 'pen  select font-of f 'color]
                    reduce [off on f/gob/size/y]"""))
                    .isEqualTo("[[" + SURFACE + " " + OUTLINE + " 1.0 " + PRIMARY + "] ["
                            + SECONDARY_CONTAINER + " _ " + ON_SECONDARY_CONTAINER + "] 40.0]");
        }

        @Test
        @DisplayName("an unticked check is an 18 box outlined in on-surface-variant with no tick; ticked, it is filled primary with an on-primary tick")
        void aCheck() {
            assertThat(viewing("[c: check {Daily}]", """
                    f: face-named w 'c
                    box-at: func [] [find find drawn f 'line-width 'box]
                    unticked: reduce [after f 'line-width  select find drawn f 'circle 'pen  copy/part box-at 4]
                    set-face f true
                    draw-face f
                    ticked: reduce [
                        select find drawn f 'line-width 'fill-pen
                        select find drawn f 'line-cap 'line
                        select find/last drawn f 'pen 'pen
                    ]
                    reduce [unticked ticked f/gob/size/y]"""))
                    .contains("17x17", ON_SURFACE_VARIANT, PRIMARY, "40.0");
        }

        @Test
        @DisplayName("a radio is a 20 ring in on-surface-variant when not chosen, and a primary ring round a 10 primary dot when chosen")
        void aRadio() {
            assertThat(viewing("[r: radio {Back}]", """
                    f: face-named w 'r
                    rings: func [] [collect [parse drawn f [any [thru 'circle set c pair! set r number! (keep r)]]]]
                    unchosen: reduce [select find drawn f 'line-width 'pen  rings]
                    set-face f true
                    draw-face f
                    chosen: reduce [select find drawn f 'line-width 'pen  select find/last drawn f 'fill-pen 'fill-pen]
                    reduce [unchosen chosen]"""))
                    .isEqualTo("[[_ [20.0 9.0 5.0]] [_ " + PRIMARY + "]]");
        }

        @Test
        @DisplayName("a field is 56 high, outlined 1 wide in outline with 4-pixel corners, and 2 wide in primary while it has the focus")
        void aField() {
            assertThat(viewing("[f: field {Shopping}]", """
                    f: face-named w 'f
                    rest: reduce [after f 'pen  after f 'line-width  corner-of f]
                    focus f
                    focused: reduce [after f 'pen  after f 'line-width]
                    reduce [f/gob/size/y rest focused select font-of f 'size]"""))
                    .isEqualTo("[56.0 [" + OUTLINE + " 1.0 4.0] [" + PRIMARY + " 2.0] 16]");
        }

        @Test
        @DisplayName("a progress bar is one track 4 high, primary over surface-variant, with no gap")
        void aProgressBar() {
            assertThat(viewing("[p: progress]", """
                    f: face-named w 'p
                    set-face f 50%
                    draw-face f
                    fills: collect [parse drawn f [any [thru 'fill-pen set c tuple! (keep c)]]]
                    reduce [f/gob/size/y fills]"""))
                    .isEqualTo("[4.0 [" + SURFACE_VARIANT + " " + PRIMARY + "]]");
        }

        @Test
        @DisplayName("a slider is a 4-high track, primary up to a round primary handle 20 across and surface-variant after it")
        void aSlider() {
            assertThat(viewing("[s: slider]", """
                    f: face-named w 's
                    fills: collect [parse drawn f [any [thru 'fill-pen set c tuple! (keep c)]]]
                    track: find drawn f 'box
                    reduce [f/gob/size/y fills  track/3/y - track/2/y  select drawn f 'circle  pick find drawn f 'circle 3]"""))
                    .startsWith("[20.0 [" + SURFACE_VARIANT + " " + PRIMARY + "] 4")
                    .endsWith(" 10.0]");
        }

        @Test
        @DisplayName("a scroller nobody has pointed at yet draws its outline-coloured thumb and both chevrons")
        void aScrollerBeforeAnyHover() {
            assertThat(viewing("[s: scroller 200x22]", """
                    f: face-named w 's
                    fills: collect [parse drawn f [any [thru 'fill-pen set c tuple! (keep c)]]]
                    reduce [
                        length? collect [parse drawn f [any [thru 'box (keep 1)]]]
                        length? collect [parse drawn f [any [thru 'line (keep 1)]]]
                        fills/2 = get-facet f 'area-fill
                    ]"""))
                    .isEqualTo("[2 2 #(true)]");
        }

        @Test
        @DisplayName("the window's backdrop is surface, and a panel is surface-container-low with 12-pixel corners")
        void theBackdropAndAPanel() {
            assertThat(viewing("[p: panel [text {inside}]]", """
                    reduce [after w/pane/1/data 'fill-pen  after face-named w 'p 'fill-pen  corner-of face-named w 'p]"""))
                    .isEqualTo("[" + SURFACE + " " + SURFACE_CONTAINER_LOW + " 12.0]");
        }

        @Test
        @DisplayName("text is body 14 in on-surface, a title 22, and a label in on-surface-variant")
        void theTypeScale() {
            assertThat(viewing("[a: text {body} b: title {Head} c: label {Name}]", """
                    reduce [
                        select font-of face-named w 'a 'size
                        select font-of face-named w 'a 'color
                        select font-of face-named w 'b 'size
                        select font-of face-named w 'c 'color
                    ]"""))
                    .isEqualTo("[14 " + ON_SURFACE + " 22 " + ON_SURFACE_VARIANT + "]");
        }

        @Test
        @DisplayName("text with the text-style code, and a code-area, are in the fixed-width font, and other text is not")
        void codeIsInTheFixedWidthFont() {
            assertThat(viewing("[said: text {x: 1} options [text-style: 'code] plain: text {x: 1} typed: code-area {x: 1}]",
                    """
                    reduce [
                        select font-of face-named w 'said 'name
                        "courier new" = select font-of face-named w 'plain 'name
                        select font-of first select face-named w 'typed 'faces 'name
                    ]"""))
                    .isEqualTo("""
                            ["courier new" #(false) "courier new"]""");
        }

        @Test
        @DisplayName("each kind of text is spaced as Google spaces it: body 0.25, body large 0.5, a label 0.1 and a title not at all")
        void theLetterSpacing() {
            assertThat(viewing("[a: text {body} b: field {large} c: button {Go} d: title {Head}]", """
                    collect [foreach name [a b c d] [keep select font-of face-named w name 'space]]"""))
                    .isEqualTo("[0.25x0 0.5x0 0.1x0 0x0]");
        }

        @Test
        @DisplayName("nothing in a window of every style is drawn with a gradient")
        void noGradients() {
            assertThat(viewing("""
                    [button {A} toggle {B} check {C} radio {D} field area progress slider scroller
                     text {E} title {F} label {G} head-bar {H} info {I} text-list [{J} {K}] box bar
                     panel [button {L}] arrow-button]""", "gradients-in w"))
                    .isEqualTo("0");
        }

        @Test
        @DisplayName("a window keeps 24 from its edge on a wide screen, and faces are 8 apart")
        void theWindowsSpacing() {
            assertThat(viewing("[a: button {A} b: button {B}]", """
                    a: face-named w 'a
                    b: face-named w 'b
                    reduce [a/gob/offset  b/gob/offset/y - (a/gob/offset/y + a/gob/size/y)]"""))
                    .isEqualTo("[24x24 8.0]");
        }

        @Test
        @DisplayName("a panel keeps 16 inside its edge")
        void aPanelsSpacing() {
            assertThat(viewing("[p: panel [a: button {A}]]", """
                    a: face-named w 'a
                    a/gob/offset"""))
                    .isEqualTo("16x16");
        }
    }

    @Nested
    @DisplayName("in the r3-2010 look")
    class In2010 {

        private final Interpreter interpreter = interpreterIn(DeclaredApp.withLook(GuiLook.R3_2010));

        private String viewing(String layout, String question) {
            return answerTo(interpreter, "w: view/no-wait " + layout + "\n" + question);
        }

        @Test
        @DisplayName("a button is 2010's: 28 high with 3-pixel corners, drawn with a gradient and a 14 bold label cast with a 2x2 shadow")
        void aButton() {
            assertThat(viewing("[go: button {Save}]", """
                    f: face-named w 'go
                    font: font-of f
                    reduce [f/gob/size/y corner-of f not none? find drawn f 'grad-pen font/shadow]"""))
                    .isEqualTo("[28.0 3.0 #(true) 2x2]");
        }

        @Test
        @DisplayName("a check is 2010's box in R3's snow, 240.240.240, and its polygon tick")
        void aCheck() {
            assertThat(viewing("[c: check {Daily}]", """
                    f: face-named w 'c
                    reduce [after f 'fill-pen  not none? find drawn f 'polygon]"""))
                    .isEqualTo("[240.240.240 #(true)]");
        }

        @Test
        @DisplayName("a window's backdrop is 2010's gold gradient, its faces 10 from the edge and 5 apart")
        void theBackdropAndSpacing() {
            assertThat(viewing("[a: button {A} b: button {B}]", """
                    a: face-named w 'a
                    b: face-named w 'b
                    reduce [
                        not none? find drawn w/pane/1/data 'grad-pen
                        a/gob/offset
                        b/gob/offset/y - (a/gob/offset/y + a/gob/size/y)
                    ]"""))
                    .isEqualTo("[#(true) 10x10 5.0]");
        }
    }

    private static List<String> writtenOnTheWindow(Interpreter interpreter, String layout) {
        answerTo(interpreter, "w: view/no-wait " + layout);
        GobValue window = (GobValue) interpreter.run("w").value();
        ObjectValue dialect = (ObjectValue) interpreter.run("system/dialects/draw").value();
        return PaintList.ofWindow(window, dialect).instructions().stream()
                .filter(PaintInstruction.Writing.class::isInstance)
                .map(PaintInstruction.Writing.class::cast)
                .flatMap(writing -> writing.runs().stream())
                .map(TextRun::text).collect(Lists.snapshot());
    }

    @ParameterizedTest(name = "in {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("a button's and a check's labels and a text list's rows are written, though each is drawn after its pen is off")
    void labelsAndRowsAreWritten(GuiLook look) {
        Interpreter interpreter = interpreterIn(DeclaredApp.withLook(look));

        assertThat(writtenOnTheWindow(interpreter, """
                [button {Save} check {Daily} text-list [{Alpha} {Beta} {Gamma}]]"""))
                .contains("Save", "Daily", "Alpha", "Beta", "Gamma");
    }

    @ParameterizedTest(name = "in {0}")
    @EnumSource(GuiLook.class)
    @DisplayName("each text list row's text sits inside its own row, below the row's middle, where no later row covers it")
    void eachRowsTextSitsInItsRow(GuiLook look) {
        Interpreter interpreter = interpreterIn(DeclaredApp.withLook(look));
        answerTo(interpreter, "w: view/no-wait [text-list [{Alpha} {Beta} {Gamma}]]");
        GobValue window = (GobValue) interpreter.run("w").value();
        ObjectValue dialect = (ObjectValue) interpreter.run("system/dialects/draw").value();
        double rowHigh = Double.parseDouble(answerTo(interpreter, """
                rows: none
                walk: func [gob] [
                    foreach sub any [gob/pane []] [
                        if all [object? sub/data 'text-list-box = sub/data/style] [rows: sub/data]
                        walk sub
                    ]
                ]
                walk w
                to decimal! second rows/facets/row-size"""));

        List<Double> baselines = PaintList.ofWindow(window, dialect).instructions().stream()
                .filter(PaintInstruction.Writing.class::isInstance)
                .map(PaintInstruction.Writing.class::cast)
                .filter(writing -> Lists.first(writing.runs()).text().matches("Alpha|Beta|Gamma"))
                .map(writing -> Lists.first(PlacedText.of(writing, TheCarriedFont.measurement()).lines().get(0)
                        .pieces()).baseline() - writing.where().down()).collect(Lists.snapshot());

        assertThat(baselines).hasSize(3).allSatisfy(baseline ->
                assertThat(baseline).isBetween(rowHigh / 2, rowHigh));
    }

    @Test
    @DisplayName("an app with no colour is drawn from Material's baseline, its primary 101.85.143")
    void noColourIsTheBaseline() {
        Interpreter interpreter = interpreterIn(DeclaredApp.NONE);

        assertThat(answerTo(interpreter, """
                w: view/no-wait [go: button {Save}]
                after face-named w 'go 'fill-pen"""))
                .isEqualTo("101.85.143");
    }
}
