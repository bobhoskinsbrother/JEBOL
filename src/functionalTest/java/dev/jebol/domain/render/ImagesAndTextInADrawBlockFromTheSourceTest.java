package dev.jebol.domain.render;

import dev.jebol.application.Bounds;
import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.ObjectValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ImagesAndTextInADrawBlockFromTheSourceTest {

    private static List<PaintInstruction> drawTheDrawingOf(String setUp, String drawBlock) {
        Interpreter interpreter = AnInterpreter.withBounds(
                Bounds.standard().grant(HostService.WINDOWS));
        String source = setUp + """

                shown: make gob! [size: 200x100]
                shown/draw: compose [""" + drawBlock + """
                ]
                shown""";
        interpreter.defineNewWordsIn(source);
        GobValue gob = (GobValue) interpreter.run(source).value();
        ObjectValue dialect =
                (ObjectValue) interpreter.run("system/dialects/draw").value();
        return PaintList.of(gob, dialect).instructions();
    }

    private static final String A_SMALL_ORANGE_SQUARE =
            "held: make image! [20x20 255.100.40]";

    @Nested
    @DisplayName("IMAGE")
    class Images {

        @Test
        @DisplayName("one corner draws it at its own size")
        void onecornerDrawsItAtItsOwnSize() {
            List<PaintInstruction> painted =
                    drawTheDrawingOf(A_SMALL_ORANGE_SQUARE, "image (held) 30x40");

            assertThat(painted).hasSize(1);
            PaintInstruction.Picture shown = (PaintInstruction.Picture) Lists.first(painted);
            assertThat(shown.where().across()).isEqualTo(30);
            assertThat(shown.where().down()).isEqualTo(40);
            assertThat(shown.wide()).isEqualTo(20);
            assertThat(shown.high()).isEqualTo(20);
        }

        @Test
        @DisplayName("two corners stretch it into the box between them")
        void stretchIntoTheBoxBetweenTwoCorners() {
            PaintInstruction.Picture shown = (PaintInstruction.Picture) Lists.first(drawTheDrawingOf(
                    A_SMALL_ORANGE_SQUARE, "image (held) 10x10 110x60"));

            assertThat(shown.where().across()).isEqualTo(10);
            assertThat(shown.wide()).isEqualTo(100);
            assertThat(shown.high()).isEqualTo(50);
        }

        @Test
        @DisplayName("with no corner at all it goes at the top left")
        void goAtTheTopLeftWithNoCorner() {
            PaintInstruction.Picture shown = (PaintInstruction.Picture)
                    Lists.first(drawTheDrawingOf(A_SMALL_ORANGE_SQUARE, "image (held)"));

            assertThat(shown.where().across()).isZero();
            assertThat(shown.where().down()).isZero();
        }

        @Test
        @DisplayName("it carries the transform standing when it was reached")
        void carryTheTransform() {
            PaintInstruction.Picture turned = (PaintInstruction.Picture) Lists.first(drawTheDrawingOf(
                    A_SMALL_ORANGE_SQUARE, "rotate 90 image (held) 10x10"));

            assertThat(turned.transform().isNone()).isFalse();
        }

        @Test
        @DisplayName("and the clip standing when it was reached")
        void carryTheClip() {
            PaintInstruction.Picture clipped = (PaintInstruction.Picture) Lists.first(drawTheDrawingOf(
                    A_SMALL_ORANGE_SQUARE,
                    "clip 5x5 40x40 image (held) 10x10"));

            assertThat(clipped.where().clip().wide()).isEqualTo(35);
        }

        @Test
        @DisplayName("a scaled image is resized here, so both renderers blit the same pixels")
        void resizeHereWhenScaled() {
            PaintInstruction.Picture shown = (PaintInstruction.Picture) Lists.first(drawTheDrawingOf(
                    A_SMALL_ORANGE_SQUARE, "image (held) 10x10 110x60"));

            assertThat(shown.pixels().size().x())
                    .as("the pixels handed over are already the size they are drawn at")
                    .isEqualTo(100);
            assertThat(shown.pixels().size().y()).isEqualTo(50);
        }

        @Test
        @DisplayName("IMAGE-FILTER says how, and NEAREST keeps the hard edges")
        void followTheImageFilter() {
            String twoColours = "held: make image! [2x2 255.0.0] held/2: 0.0.255";
            PaintInstruction.Picture blocky = (PaintInstruction.Picture) Lists.first(drawTheDrawingOf(
                    twoColours,
                    "image-filter nearest resample 1 image (held) 0x0 40x40"));
            PaintInstruction.Picture smooth = (PaintInstruction.Picture) Lists.first(drawTheDrawingOf(
                    twoColours,
                    "image-filter bilinear resample 1 image (held) 0x0 40x40"));

            assertThat(collectEveryColourIn(blocky))
                    .as("nearest only ever repeats the colours it was given")
                    .hasSizeLessThanOrEqualTo(2);
            assertThat(collectEveryColourIn(smooth))
                    .as("bilinear blends, so there are colours in between")
                    .hasSizeGreaterThan(2);
        }

        private static java.util.Set<String> collectEveryColourIn(
                PaintInstruction.Picture shown) {

            java.util.Set<String> seen = new java.util.HashSet<>();
            int wide = (int) Math.round(shown.pixels().size().x());
            int high = (int) Math.round(shown.pixels().size().y());
            for (int pixel = 1; pixel <= wide * high; pixel++) {
                int[] parts = shown.pixels().readPixelAt(pixel);
                seen.add(parts[0] + "," + parts[1] + "," + parts[2]);
            }
            return seen;
        }

        @Test
        @DisplayName("and anything that is not an image paints nothing")
        void paintNothingForAnythingElse() {
            assertThat(drawTheDrawingOf("", "image 10x10 20x20")).isEmpty();
        }
    }

    @Nested
    @DisplayName("TEXT")
    class Text {

        @Test
        @DisplayName("writes the strings of its block at the offset it was given")
        void writesTheStringsOfItsBlock() {
            List<PaintInstruction> painted =
                    drawTheDrawingOf("", "text vectorial 20x30 160x40 [{hello}]");

            assertThat(painted).hasSize(1);
            PaintInstruction.Writing written =
                    (PaintInstruction.Writing) Lists.first(painted);
            assertThat(written.text()).isEqualTo("hello");
            assertThat(written.where().across()).isEqualTo(20);
            assertThat(written.where().down()).isEqualTo(30);
        }

        @Test
        @DisplayName("each string is its own run of one line, in the order written")
        void writesEachStringAsItsOwnRun() {
            List<PaintInstruction> painted =
                    drawTheDrawingOf("", "text vectorial 0x0 200x40 [{one} {two}]");

            assertThat(painted).hasSize(1);
            assertThat(((PaintInstruction.Writing) Lists.first(painted)).runs())
                    .extracting(TextRun::text).containsExactly("one", "two");
        }

        @Test
        @DisplayName("BOLD and ITALIC before a string style it, and the slash turns it off")
        void boldAndItalicStyleWhatFollows() {
            List<TextRun> runs = ((PaintInstruction.Writing) Lists.first(drawTheDrawingOf("",
                    "text vectorial 0x0 200x40 [bold {loud} /bold {quiet} italic {leaning}]"))).runs();

            assertThat(runs).hasSize(3);
            assertThat(runs.get(0).bold()).isTrue();
            assertThat(runs.get(1).bold()).isFalse();
            assertThat(runs.get(2).italic()).isTrue();
        }

        @Test
        @DisplayName("a number sets the size and a tuple sets the colour of what follows")
        void anumberSetsTheSizeAndATupleTheColour() {
            List<PaintInstruction> painted = drawTheDrawingOf("",
                    "text vectorial 0x0 200x40 [24 255.0.0 {big and red}]");

            TextRun written = Lists.first(((PaintInstruction.Writing) painted.get(0)).runs());
            assertThat(written.size()).isEqualTo(24);
            assertThat(written.colour()).isEqualTo(new Colour(255, 0, 0));
        }

        @Test
        @DisplayName("it takes its colour from the pen")
        void ittakesItsColourFromThePen() {
            TextRun written = Lists.first(((PaintInstruction.Writing) drawTheDrawingOf(
                    "", "pen 255.0.0 text vectorial 0x0 200x40 [{red}]").get(0)).runs());

            assertThat(written.colour()).isEqualTo(new Colour(255, 0, 0));
        }

        @Test
        @DisplayName("with the pen off it still writes, in black, as the 2010 GUI writes a text list's rows after pen false")
        void writesInBlackWithThePenOff() {
            TextRun written = Lists.first(((PaintInstruction.Writing) drawTheDrawingOf(
                    "", "pen off text vectorial 0x0 200x40 [{rows}]").get(0)).runs());

            assertThat(written.text()).isEqualTo("rows");
            assertThat(written.colour()).isEqualTo(Colour.BLACK);
        }

        @Test
        @DisplayName("and with the pen off a font's colour is the text's colour")
        void writesInTheFontsColourWithThePenOff() {
            TextRun written = Lists.first(((PaintInstruction.Writing) drawTheDrawingOf("""
                    written: reduce ['font make object! [color: 0.0.255] {blue}]""", """
                    pen off text vectorial 0x0 200x40 (reduce [written])""").get(0)).runs());

            assertThat(written.colour()).isEqualTo(new Colour(0, 0, 255));
        }

        @Test
        @DisplayName("and a block with no strings in it writes nothing")
        void ablockWithNoStringsWritesNothing() {
            assertThat(drawTheDrawingOf("", "text vectorial 0x0 200x40 [bold italic]"))
                    .isEmpty();
            assertThat(drawTheDrawingOf("", "text vectorial 0x0 200x40 []")).isEmpty();
        }
    }
}
