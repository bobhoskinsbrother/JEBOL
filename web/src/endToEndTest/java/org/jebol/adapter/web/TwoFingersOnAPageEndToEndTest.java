package org.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openqa.selenium.By;
import org.openqa.selenium.Rectangle;
import org.openqa.selenium.interactions.PointerInput;
import org.openqa.selenium.interactions.Sequence;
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
        Sequence moving = new Sequence(finger, 0)
                .addAction(finger.createPointerMove(Duration.ZERO, PointerInput.Origin.viewport(),
                        canvas.getX() + across, canvas.getY() + down))
                .addAction(finger.createPointerDown(PointerInput.MouseButton.LEFT.asArg()));
        for (int step = 1; step <= STEPS; step++) {
            moving.addAction(finger.createPointerMove(STEP, PointerInput.Origin.viewport(),
                    canvas.getX() + across, canvas.getY() + down + by * step / STEPS));
        }
        return moving.addAction(finger.createPointerUp(PointerInput.MouseButton.LEFT.asArg()));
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
