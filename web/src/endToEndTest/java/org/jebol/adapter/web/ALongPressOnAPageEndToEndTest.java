package org.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openqa.selenium.By;
import org.openqa.selenium.Rectangle;
import org.openqa.selenium.interactions.Pause;
import org.openqa.selenium.interactions.PointerInput;
import org.openqa.selenium.interactions.Sequence;
import org.openqa.selenium.remote.RemoteWebDriver;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class ALongPressOnAPageEndToEndTest {

    private static final Duration HELD = Duration.ofMillis(900);
    private static final Duration TAPPED = Duration.ofMillis(60);

    private final PageBrowsers browsers;

    ALongPressOnAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    private static void touch(AnOperatorAtThePage operator, int[] place, Duration held) {
        Rectangle canvas = operator.browser().findElement(By.id("screen")).getRect();
        PointerInput finger = new PointerInput(PointerInput.Kind.TOUCH, "finger");
        Sequence pressing = new Sequence(finger, 0)
                .addAction(finger.createPointerMove(Duration.ZERO, PointerInput.Origin.viewport(),
                        canvas.getX() + place[0], canvas.getY() + place[1]))
                .addAction(finger.createPointerDown(PointerInput.MouseButton.LEFT.asArg()))
                .addAction(new Pause(finger, held))
                .addAction(finger.createPointerUp(PointerInput.MouseButton.LEFT.asArg()));
        ((RemoteWebDriver) operator.browser()).perform(List.of(pressing));
    }

    private static int[] readPlaceAfter(AnOperatorAtThePage operator, String start) {
        operator.waitUntilOutputHas(start);
        String line = operator.readOutput().stream().filter(said -> said.startsWith(start)).findFirst().orElseThrow();
        String[] parts = line.substring(start.length()).trim().split("x");
        return new int[] {(int) Double.parseDouble(parts[0]), (int) Double.parseDouble(parts[1])};
    }

    @Test
    @DisplayName("a finger held on a field's word selects it, and the menu's Copy puts it on the clipboard")
    void aLongPressCopiesAWord() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running("""
                w: view/no-wait [words: field 300x24 "hello world" box 300x150]
                walk: func [gob] [
                    foreach sub any [gob/pane []] [
                        if all [object? sub/data 'words = select sub/data 'name] [words: sub/data]
                        walk sub
                    ]
                ]
                walk w
                shown: first words/gob/pane
                world-at: second map-gob-offset/reverse shown
                    1x8 + caret-to-offset shown back tail shown/text at words/facets/text-edit 9
                loop 4 [wait [gui-event-port 0]]
                print rejoin ["world-at " w/offset + world-at]
                until [
                    wait [gui-event-port 0:00:00.1]
                    all [block? touch-selection/menu-places not empty? touch-selection/menu-places]
                ]
                print rejoin ["selected " copy/part words/state/mark-head words/state/mark-tail]
                print rejoin ["copy-at " touch-menu-place 'copy]
                until [
                    wait [gui-event-port 0:00:00.1]
                    none? touch-selection/face
                ]
                print rejoin ["clipboard " read clipboard://]
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            int[] world = readPlaceAfter(operator, "world-at ");

            touch(operator, world, HELD);
            int[] copy = readPlaceAfter(operator, "copy-at ");
            touch(operator, copy, TAPPED);
            operator.waitForThePromptSaying("copied");
            operator.accepts();

            operator.waitUntilOutputHas("clipboard ");
            assertThat(operator.readOutput()).contains("selected world", "clipboard world");
        }
    }
}
