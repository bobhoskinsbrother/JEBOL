package dev.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openqa.selenium.Keys;
import org.openqa.selenium.Platform;
import org.openqa.selenium.interactions.Actions;

import java.io.IOException;

@ExtendWith(TheSuitesPageBrowsers.class)
class TheKeysOfAFieldOnAPageEndToEndTest {

    private static final Keys COMMAND =
            Platform.getCurrent().is(Platform.MAC) ? Keys.COMMAND : Keys.CONTROL;

    private static final String APP = """
            w: view/no-wait [one: field 300x56 "abc" group [notes: area 300x100]]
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
            one: named 'one  notes: named 'notes
            focus one
            move-cursor one 'tail 1 none
            held: none
            print "ready"
            forever [
                wait [gui-event-port 0:00:00.02]
                now-held: rejoin ["one <" get-face one "> notes <" replace/all copy get-face notes newline "/" ">"]
                if held <> now-held [print held: now-held]
            ]
            """;

    private final PageBrowsers browsers;

    TheKeysOfAFieldOnAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    private static void holds(AnOperatorAtThePage operator, String one, String notes) {
        operator.waitUntilOutputHas(String.format("one <%s> notes <%s>", one, notes));
    }

    private static void presses(AnOperatorAtThePage operator, Keys held, CharSequence key) {
        new Actions(operator.browser()).keyDown(held).sendKeys(key).keyUp(held).perform();
    }

    @Test
    @DisplayName("the arrows, Home, End and Delete move in a field and take out what follows, and Shift with an arrow marks text")
    void movesInAField() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(APP);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputHas("ready");

            operator.types(Keys.ARROW_LEFT, "1");
            holds(operator, "ab1c", "");
            operator.types(Keys.HOME, "2");
            holds(operator, "2ab1c", "");
            operator.types(Keys.ARROW_RIGHT, Keys.DELETE);
            holds(operator, "2a1c", "");
            operator.types(Keys.END, "3");
            holds(operator, "2a1c3", "");
            presses(operator, Keys.SHIFT, Keys.ARROW_LEFT);
            operator.types("4");
            holds(operator, "2a1c4", "");
        }
    }

    @Test
    @DisplayName("Control, or Command on a Mac, with A, X, C and V marks, cuts, copies and pastes")
    void cutsAndPastes() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(APP);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputHas("ready");

            presses(operator, COMMAND, "a");
            presses(operator, COMMAND, "x");
            holds(operator, "", "");
            presses(operator, COMMAND, "v");
            holds(operator, "abc", "");
            presses(operator, COMMAND, "a");
            presses(operator, COMMAND, "c");
            operator.types(Keys.END, "-");
            holds(operator, "abc-", "");
            presses(operator, COMMAND, "v");
            holds(operator, "abc-abc", "");
        }
    }

    @Test
    @DisplayName("Tab goes into a group, and the arrows move between the lines of an area")
    void movesInAnArea() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(APP);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputHas("ready");

            operator.types(Keys.TAB, "ab", Keys.ENTER, "cd");
            holds(operator, "abc", "ab/cd");
            operator.types(Keys.ARROW_UP, Keys.HOME, "1", Keys.ARROW_DOWN, Keys.END, "2");
            holds(operator, "abc", "1ab/cd2");
        }
    }
}
