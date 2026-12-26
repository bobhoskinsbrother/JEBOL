package dev.jebol.adapter.host;

import dev.jebol.application.Bounds;
import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import dev.jebol.application.TheCarriedFace;
import dev.jebol.application.TheCarriedFont;
import dev.jebol.domain.host.ScreenMetric;
import dev.jebol.domain.host.ScreenPort;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.PairValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.awt.*;
import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DesktopScreenFromTheSourceTest {

    private static GobValue makeAGobFrom(String source) {
        Interpreter interpreter = AnInterpreter.withBounds(
                Bounds.standard().grant(HostService.WINDOWS));
        interpreter.defineNewWordsIn(source);
        return (GobValue) interpreter.run(source).value();
    }

    private static BufferedImage paint(GobValue gob, int wide, int high) {
        BufferedImage surface =
                new BufferedImage(wide, high, BufferedImage.TYPE_INT_ARGB);
        Graphics2D onto = surface.createGraphics();
        try {
            Java2DSurface.paint(onto, gob, TheCarriedFont.measurement(), TheCarriedFace.faces());
        } finally {
            onto.dispose();
        }
        return surface;
    }

    private static Color readTheColourAt(BufferedImage surface, int across, int down) {
        return new Color(surface.getRGB(across, down), true);
    }

    @Nested
    @DisplayName("what a gob paints")
    class ThePainting {

        @Test
        @DisplayName("a colour gob fills its whole area with that colour")
        void fillsAColoursArea() {
            BufferedImage surface = paint(
                    makeAGobFrom("make gob! [size: 40x30 color: 200.100.50]"), 60, 50);

            assertThat(readTheColourAt(surface, 0, 0)).isEqualTo(new Color(200, 100, 50));
            assertThat(readTheColourAt(surface, 39, 29)).isEqualTo(new Color(200, 100, 50));
        }

        @Test
        @DisplayName("and nothing outside it, because a gob is clipped to its size")
        void paintsNothingOutsideItself() {
            BufferedImage surface = paint(
                    makeAGobFrom("make gob! [size: 40x30 color: 200.100.50]"), 60, 50);

            assertThat(readTheColourAt(surface, 40, 0).getAlpha())
                    .as("one pixel past the right edge")
                    .isZero();
            assertThat(readTheColourAt(surface, 0, 30).getAlpha())
                    .as("one pixel past the bottom edge")
                    .isZero();
        }

        @Test
        @DisplayName("a gob of no size paints nothing at all")
        void paintsNothingForNoSize() {
            BufferedImage surface = paint(
                    makeAGobFrom("make gob! [size: 0x0 color: 255.0.0]"), 10, 10);

            assertThat(readTheColourAt(surface, 0, 0).getAlpha()).isZero();
        }

        @Test
        @DisplayName("the fourth octet is opacity, running the same way Java's alpha does")
        void readsTheFourthOctetAsOpacity() {
            BufferedImage opaque = paint(
                    makeAGobFrom("make gob! [size: 10x10 color: 255.0.0.255]"), 10, 10);
            BufferedImage invisible = paint(
                    makeAGobFrom("make gob! [size: 10x10 color: 255.0.0.0]"), 10, 10);

            assertThat(readTheColourAt(opaque, 5, 5).getAlpha()).isEqualTo(255);
            assertThat(readTheColourAt(invisible, 5, 5).getAlpha()).isZero();
        }

        @Test
        @DisplayName("and three octets mean opaque, because a fourth of 255 is filled in")
        void paintsThreeOctetsOpaque() {
            assertThat(readTheColourAt(paint(
                    makeAGobFrom("make gob! [size: 10x10 color: 0.128.0]"), 10, 10), 5, 5))
                    .isEqualTo(new Color(0, 128, 0, 255));
        }

        @Test
        @DisplayName("a child paints over its parent, at the child's own offset")
        void achildPaintsOverItsParent() {
            BufferedImage surface = paint(makeAGobFrom("""
                    parent: make gob! [size: 40x40 color: 0.0.255]
                    append parent make gob! [offset: 10x10 size: 10x10 color: 255.255.0]
                    parent"""), 40, 40);

            assertThat(readTheColourAt(surface, 5, 5))
                    .as("outside the child, the parent shows")
                    .isEqualTo(new Color(0, 0, 255));
            assertThat(readTheColourAt(surface, 15, 15))
                    .as("inside it, the child does")
                    .isEqualTo(new Color(255, 255, 0));
            assertThat(readTheColourAt(surface, 25, 25))
                    .as("and past the child again, the parent")
                    .isEqualTo(new Color(0, 0, 255));
        }

        @Test
        @DisplayName("and a child is clipped to its parent, however big it says it is")
        void achildIsClippedToItsParent() {
            BufferedImage surface = paint(makeAGobFrom("""
                    parent: make gob! [size: 20x20 color: 0.0.255]
                    append parent make gob! [offset: 10x10 size: 100x100 color: 255.255.0]
                    parent"""), 60, 60);

            assertThat(readTheColourAt(surface, 15, 15)).isEqualTo(new Color(255, 255, 0));
            assertThat(readTheColourAt(surface, 25, 25).getAlpha())
                    .as("the child claimed a hundred pixels and the parent has twenty")
                    .isZero();
        }

        @Test
        @DisplayName("a gob's alpha makes what it paints see-through")
        void seesThroughWithAlpha() {
            BufferedImage surface = paint(makeAGobFrom("""
                    parent: make gob! [size: 20x20 color: 0.0.0]
                    append parent make gob! [size: 20x20 color: 255.255.255 alpha: 128]
                    parent"""), 20, 20);

            Color blended = readTheColourAt(surface, 10, 10);
            assertThat(blended.getRed())
                    .as("half white over black is a grey, not either of them")
                    .isBetween(100, 155);
        }

        @Test
        @DisplayName("a draw block paints nothing yet, and that is a named gap")
        void adrawBlockPaintsNothing() {
            BufferedImage surface = paint(
                    makeAGobFrom("make gob! [size: 20x20 draw: [pen 255.0.0 line 0x0 20x20]]"),
                    20, 20);

            assertThat(readTheColourAt(surface, 10, 10).getAlpha()).isZero();
        }
    }

    @Nested
    @DisplayName("with no display, which is every machine the suite runs on")
    class TheHeadlessMachine {

        @Test
        @DisplayName("the suite really is headless, or the rest of this proves nothing")
        void runsTheSuiteHeadless() {
            assertThat(GraphicsEnvironment.isHeadless())
                    .as("build.gradle.kts sets java.awt.headless=true, and these "
                            + "tests exist to exercise the refusal path")
                    .isTrue();
        }

        @Test
        @DisplayName("the adapter says it has no display")
        void hasNoDisplay() {
            assertThat(DesktopScreen.onThisMachine(new ClasspathFiles()).hasDisplay()).isFalse();
        }

        @Test
        @DisplayName("every measurement is zero rather than a guess")
        void measuresZeroEverywhere() {
            DesktopScreen screen = DesktopScreen.onThisMachine(new ClasspathFiles());

            for (ScreenMetric metric : ScreenMetric.values()) {
                if (metric.isCount()) {
                    continue;
                }
        assertThat(screen.measure(metric, 0))
                .as("%s", metric.spelling())
                .isEqualTo(PairValue.of(0, 0));
            }
        }

        @Test
        @DisplayName("and there are no displays to count")
        void countsNoDisplays() {
            assertThat(DesktopScreen.onThisMachine(new ClasspathFiles()).displayCount()).isZero();
        }

        @Test
        @DisplayName("taking the root gob is accepted, so the library still loads")
        void acceptsTakingTheRoot() {
            DesktopScreen screen = DesktopScreen.onThisMachine(new ClasspathFiles());

            screen.takeAsRoot(GobValue.empty());

            assertThat(screen.acceptNextEvent()).isEmpty();
        }

        @Test
        @DisplayName("but showing refuses, because that is the one that needs pixels")
        void refusesToShow() {
            DesktopScreen screen = DesktopScreen.onThisMachine(new ClasspathFiles());

            assertThatThrownBy(() -> screen.show(GobValue.empty()))
                    .isInstanceOf(ScreenPort.Denied.class)
                    .hasMessageContaining("no display");
        }

        @Test
        @DisplayName("and an interpreter given this screen refuses to view, by that name")
        void refusesAnInterpretersView() {
            Interpreter interpreter = Interpreter.createOn(
                    AnInterpreter.standardPorts().withScreen(DesktopScreen.onThisMachine(new ClasspathFiles())),
                    OutputPort.discard(),
                    Bounds.standard().grant(HostService.WINDOWS));
            String script = """
                    e: try [view/no-wait make gob! [size: 100x100]]
                    either error? e [form e/arg1] ["no error at all"]""";
            interpreter.defineNewWordsIn(script);

            assertThat(interpreter.display(interpreter.run(script)))
                    .contains("not present");
        }

        @Test
        @DisplayName("and the root gob it is given is sized at nothing")
        void sizesTheRootAtNothing() {
            Interpreter interpreter = Interpreter.createOn(
                    AnInterpreter.standardPorts().withScreen(DesktopScreen.onThisMachine(new ClasspathFiles())),
                    OutputPort.discard(),
                    Bounds.standard().grant(HostService.WINDOWS));

            assertThat(interpreter.display(interpreter.run(
                    "system/view/screen-gob/size"))).isEqualTo("0x0");
        }
    }
}
