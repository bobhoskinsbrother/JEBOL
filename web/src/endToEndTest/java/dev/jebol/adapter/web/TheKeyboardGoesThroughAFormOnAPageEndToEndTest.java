package dev.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openqa.selenium.Keys;
import org.openqa.selenium.interactions.Actions;

import java.io.IOException;

@ExtendWith(TheSuitesPageBrowsers.class)
class TheKeyboardGoesThroughAFormOnAPageEndToEndTest {

    private static final String APP = """
            view/no-wait [
                tab-order [address pass enter create]
                address: field 300x56
                group 2 [pass: password-field 240x56 eye: button "Show" options [tab-stop: false]]
                create: button "Create" do [print "create"]
                enter: button "Sign in" do [print rejoin ["<" get-face address "> <" get-face pass ">"]]
                keep-in: check "Keep me signed in" do [print rejoin ["keep " value]]
                size: slider do [print rejoin ["size " round/to to decimal! value 0.01]]
            ]
            print "ready"
            wait none
            """;

    private final PageBrowsers browsers;

    TheKeyboardGoesThroughAFormOnAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @Test
    @DisplayName("a form is filled in, sent and gone through with the keyboard alone, from the moment its page is open")
    void fillsInAForm() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(APP);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputHas("ready");

            new Actions(operator.browser()).sendKeys(Keys.TAB).perform();
            operator.types("me", Keys.TAB, "secret", Keys.TAB, Keys.SPACE);
            operator.waitUntilOutputHas("<me> <secret>");
            operator.types(Keys.TAB, Keys.ENTER);
            operator.waitUntilOutputHas("create");
            operator.types(Keys.TAB, Keys.SPACE);
            operator.waitUntilOutputHas("keep true");
            operator.types(Keys.TAB, Keys.ARROW_RIGHT);
            operator.waitUntilOutputHas("size 0.01");
            new Actions(operator.browser()).keyDown(Keys.SHIFT).sendKeys(Keys.TAB).keyUp(Keys.SHIFT).perform();
            operator.types(Keys.SPACE);
            operator.waitUntilOutputHas("keep false");
            operator.types(Keys.TAB, Keys.TAB, "2", Keys.ENTER, Keys.ENTER, Keys.TAB, "3", Keys.TAB, Keys.TAB, Keys.ENTER);
            operator.waitUntilOutputHas("<3> <secret>");
        }
    }
}
