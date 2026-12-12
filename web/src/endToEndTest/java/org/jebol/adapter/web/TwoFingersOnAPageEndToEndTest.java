package org.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.Rectangle;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.interactions.Actions;
import org.openqa.selenium.interactions.PointerInput;
import org.openqa.selenium.interactions.Sequence;
import org.openqa.selenium.interactions.WheelInput;
import org.openqa.selenium.remote.RemoteWebDriver;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class TwoFingersOnAPageEndToEndTest {

    private static final int STEPS = 10;
    private static final Duration STEP = Duration.ofMillis(20);

    private final PageBrowsers browsers;

    TwoFingersOnAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    private static Sequence fingerMovingDown(PointerInput finger, Rectangle canvas, int across, int down, int by) {
        return fingerMoving(finger, canvas, new int[] {across, down}, new int[] {across, down + by});
    }

    private static Sequence fingerMoving(PointerInput finger, Rectangle canvas, int[] from, int[] to) {
        Sequence moving = new Sequence(finger, 0)
                .addAction(finger.createPointerMove(Duration.ZERO, PointerInput.Origin.viewport(),
                        canvas.getX() + from[0], canvas.getY() + from[1]))
                .addAction(finger.createPointerDown(PointerInput.MouseButton.LEFT.asArg()));
        for (int step = 1; step <= STEPS; step++) {
            moving.addAction(finger.createPointerMove(STEP, PointerInput.Origin.viewport(),
                    canvas.getX() + from[0] + (to[0] - from[0]) * step / STEPS,
                    canvas.getY() + from[1] + (to[1] - from[1]) * step / STEPS));
        }
        return moving.addAction(finger.createPointerUp(PointerInput.MouseButton.LEFT.asArg()));
    }

    private static final String A_FACE_THAT_ZOOMS = """
            load-gui
            stylize [zoomer: box [actors: [on-zoom: [set 'zoomed zoomed * arg/data  set 'how arg/flags]]]]
            zoomed: 1.0  how: none
            w: view/no-wait [z: zoomer 300x300]
            loop 4 [wait [gui-event-port 0]]
            print rejoin ["middle-at " w/offset + (w/size / 2)]
            until [
                wait [gui-event-port 0:00:00.1]
                zoomed <> 1.0
            ]
            print rejoin ["zoomed " either zoomed > 1.0 ["in"] ["out"] " " mold how]
            """;

    @Test
    @DisplayName("two fingers drawn apart on a face that takes on-zoom zoom it in, saying touch")
    void twoFingersDrawnApartZoom() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(A_FACE_THAT_ZOOMS);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            int[] middle = readPlaceAfter(operator, "middle-at ");
            Rectangle canvas = operator.browser().findElement(By.id("screen")).getRect();
            PointerInput first = new PointerInput(PointerInput.Kind.TOUCH, "first");
            PointerInput second = new PointerInput(PointerInput.Kind.TOUCH, "second");

            ((RemoteWebDriver) operator.browser()).perform(List.of(
                    fingerMoving(first, canvas, new int[] {middle[0] - 40, middle[1]}, new int[] {middle[0] - 100, middle[1]}),
                    fingerMoving(second, canvas, new int[] {middle[0] + 40, middle[1]}, new int[] {middle[0] + 100, middle[1]})));

            operator.waitUntilOutputHas("zoomed ");
            assertThat(operator.readOutput()).contains("zoomed in [touch]");
        }
    }

    @Test
    @DisplayName("Ctrl and the wheel turned away from the operator over a face that takes on-zoom zoom it in, saying control")
    void controlAndTheWheelZoom() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(A_FACE_THAT_ZOOMS);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            int[] middle = readPlaceAfter(operator, "middle-at ");
            WebElement canvas = operator.browser().findElement(By.id("screen"));
            Rectangle place = canvas.getRect();

            new Actions(operator.browser())
                    .keyDown(Keys.CONTROL)
                    .scrollFromOrigin(WheelInput.ScrollOrigin.fromViewport(place.getX() + middle[0], place.getY() + middle[1]),
                            0, -100)
                    .keyUp(Keys.CONTROL)
                    .perform();

            operator.waitUntilOutputHas("zoomed ");
            assertThat(operator.readOutput()).contains("zoomed in [control]");
        }
    }

    private static int[] readPlaceAfter(AnOperatorAtThePage operator, String start) {
        operator.waitUntilOutputHas(start);
        String line = operator.readOutput().stream().filter(said -> said.startsWith(start)).findFirst().orElseThrow();
        String[] parts = line.substring(start.length()).trim().split("x");
        return new int[] {(int) Double.parseDouble(parts[0]), (int) Double.parseDouble(parts[1])};
    }

    @Test
    @DisplayName("two fingers moving up together scroll a window taller than the page")
    void twoFingersScrollATallWindow() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running("""
                w: view/no-wait [box 300x700 box 300x700 box 300x700]
                loop 4 [wait [gui-event-port 0]]
                was: w/1/offset/y
                print rejoin ["middle-at " w/offset + (w/size / 2)]
                until [
                    wait [gui-event-port 0:00:00.1]
                    w/1/offset/y <> was
                ]
                print rejoin ["scrolled-by " was - w/1/offset/y]
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            int[] middle = readPlaceAfter(operator, "middle-at ");
            Rectangle canvas = operator.browser().findElement(By.id("screen")).getRect();
            PointerInput first = new PointerInput(PointerInput.Kind.TOUCH, "first");
            PointerInput second = new PointerInput(PointerInput.Kind.TOUCH, "second");

            ((RemoteWebDriver) operator.browser()).perform(List.of(
                    fingerMovingDown(first, canvas, middle[0] - 50, middle[1] + 100, -200),
                    fingerMovingDown(second, canvas, middle[0] + 50, middle[1] + 100, -200)));

            operator.waitUntilOutputHas("scrolled-by ");
            assertThat(operator.readOutput()).noneMatch(said -> said.startsWith("scrolled-by -"));
        }
    }
}
