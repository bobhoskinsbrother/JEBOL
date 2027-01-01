package dev.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.Rectangle;
import org.openqa.selenium.interactions.Actions;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class APasswordFieldOnAPageEndToEndTest {

    private static final String SAVED = "saved-by-firefox";

    private static final String APP = """
            w: view/no-wait [pass: password-field %s 300x56 box 300x150]
            walk: func [gob] [
                foreach sub any [gob/pane []] [
                    if all [object? sub/data 'pass = select sub/data 'name] [pass: sub/data]
                    walk sub
                ]
            ]
            walk w
            focus pass
            held: copy get-face pass
            corner: map-gob-offset/reverse pass/gob 0x0
            print rejoin ["corner " to pair! corner/1/offset + corner/2]
            forever [
                wait [gui-event-port 0:00:00.02]
                if held <> get-face pass [
                    held: copy get-face pass
                    print rejoin ["holds " held]
                    if find held "?" [set-face/field pass false 'hidden print "shown"]
                    if find held "!" [set-face/field pass true 'hidden print "hidden"]
                ]
            ]
            """;

    private final PageBrowsers browsers;

    APasswordFieldOnAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    private static String appHolding(String password) {
        return String.format(APP, password);
    }

    private static Rectangle inputOn(AnOperatorAtThePage operator) {
        return operator.browser().findElement(By.id("jebol-typing")).getRect();
    }

    private static int[] readCorner(AnOperatorAtThePage operator) {
        operator.waitUntilOutputHas("corner ");
        String said = operator.readOutput().stream().filter(line -> line.startsWith("corner ")).findFirst().orElseThrow();
        String[] parts = said.substring("corner ".length()).split("x");
        return new int[] {(int) Math.round(Double.parseDouble(parts[0])), (int) Math.round(Double.parseDouble(parts[1]))};
    }

    private static Object whatIsInTheMiddleOfTheInput(AnOperatorAtThePage operator) {
        return operator.runsInThePage("""
                const box = document.getElementById('jebol-typing').getBoundingClientRect();
                return document.elementFromPoint(box.left + box.width / 2, box.top + box.height / 2).id;""");
    }

    @Test
    @DisplayName("is typed through a password input that lies over it, lets a press through and keeps nothing")
    void isTypedThroughAPasswordInput() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(appHolding("{}"));
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            int[] corner = readCorner(operator);

            operator.types("sesame");
            operator.waitUntilOutputContains("holds sesame");

            assertThat(operator.readTheAttributeOf("jebol-typing", "type")).isEqualTo("password");
            assertThat(operator.readTheAttributeOf("jebol-typing", "autocomplete")).isEqualTo("current-password");
            assertThat(operator.readTheValueOf("jebol-typing")).isEmpty();
            assertThat(inputOn(operator)).isEqualTo(new Rectangle(corner[0], corner[1], 56, 300));
            assertThat(whatIsInTheMiddleOfTheInput(operator)).isEqualTo("screen");
            assertThat((String) operator.runsInThePage("return document.documentElement.outerHTML"))
                    .doesNotContain("sesame");
        }
    }

    @Test
    @DisplayName("is typed through a plain input out of sight while it shows its text, and typing goes on after either change")
    void isPlainWhileShown() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(appHolding("{}"));
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.types("a?");
            operator.waitUntilOutputContains("shown");
            operator.types("b");
            operator.waitUntilOutputContains("holds a?b");

            assertThat(operator.readTheAttributeOf("jebol-typing", "type")).isEqualTo("text");
            assertThat(operator.readTheAttributeOf("jebol-typing", "autocomplete")).isEqualTo("off");
            assertThat(inputOn(operator).getWidth()).isEqualTo(1);

            operator.types(Keys.BACK_SPACE, Keys.BACK_SPACE, "!");
            operator.waitUntilOutputContains("hidden");
            operator.types("c");
            operator.waitUntilOutputContains("holds a!c");

            assertThat(operator.readTheAttributeOf("jebol-typing", "type")).isEqualTo("password");
            assertThat(operator.readTheAttributeOf("jebol-typing", "autocomplete")).isEqualTo("new-password");
        }
    }

    @Test
    @DisplayName("leaves a plain input out of sight once somebody presses elsewhere")
    void isPlainOnceLeft() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(appHolding("{}"));
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.types("a");
            operator.waitUntilOutputContains("holds a");

            new Actions(operator.browser()).moveToLocation(5, 5).click().perform();
            operator.waitUntilTypingIs("text");

            assertThat(inputOn(operator).getWidth()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("holds what a password manager fills in, in place of what was typed")
    void aFillReplacesWhatWasTyped() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(appHolding("{}"));
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.types("abc");
            operator.waitUntilOutputContains("holds abc");

            operator.runsInThePage("""
                    const typing = document.getElementById('jebol-typing');
                    typing.value = 'filled';
                    typing.dispatchEvent(new Event('input', { bubbles: true }));""");

            operator.waitUntilOutputContains("holds filled");
            assertThat(operator.readTheValueOf("jebol-typing")).isEmpty();
        }
    }

    @Test
    @DisplayName("is filled in by Firefox's own password manager when it is empty")
    void firefoxFillsAnEmptyOne() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(appHolding("{}"));
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "firefox", runner)
                     .whoseFirefoxSavedThePassword(SAVED).opensThePage()) {

            operator.waitUntilOutputContains("holds " + SAVED);

            assertThat(operator.readTheValueOf("jebol-typing")).isEmpty();
        }
    }

    @Test
    @DisplayName("keeps its own text when Firefox has a password saved for the site")
    void firefoxLeavesAFilledOne() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(appHolding("{mine}"));
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "firefox", runner)
                     .whoseFirefoxSavedThePassword(SAVED).opensThePage()) {
            operator.waitUntilOutputHas("corner ");

            operator.types("x");
            operator.waitUntilOutputHas("holds ");

            assertThat(operator.readOutput()).contains("holds xmine").noneMatch(line -> line.contains(SAVED));
        }
    }
}
