package dev.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openqa.selenium.Keys;
import org.openqa.selenium.interactions.Actions;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class AnActionThatWaitsOnAPageEndToEndTest {

    private final PageBrowsers browsers;

    AnActionThatWaitsOnAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @Test
    @DisplayName("thirty presses that come while an action waits are each handled after the one before, and the page goes on")
    void handlesEachAfterTheOther() throws IOException {
        String app = """
                deep: deepest: pressed: 0
                view/no-wait [
                    one: field 300x56
                    go: button "Go" do [
                        deep: deep + 1  deepest: max deep deepest  pressed: pressed + 1
                        loop 3 [wait 0:00:00.016]
                        deep: deep - 1
                        if pressed = 30 [print ["deepest" deepest]]
                    ]
                    last-one: button "End" do [print "still going"]
                ]
                print "ready"
                wait none
                """;
        try (ShippedRunner runner = new ShippedRunner().running(app);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputHas("ready");

            new Actions(operator.browser()).sendKeys(Keys.TAB).perform();
            operator.types(Keys.TAB, Keys.SPACE.toString().repeat(30));
            operator.waitUntilOutputHas("deepest 1");
            operator.types(Keys.TAB, Keys.SPACE);
            operator.waitUntilOutputHas("still going");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"chrome", "firefox"})
    @DisplayName("nesting too deep, by any way there is, is an error a script can catch, and the page goes on")
    void catchesTooMuchNesting(String browser) throws IOException {
        String app = """
                down: func [n] [either n = 0 [0] [1 + down n - 1]]
                print ["fifty" down 50]
                foreach body [
                    [either true [next-down] []]
                    [foreach x [1] [next-down]]
                    [loop 1 [if true [case [true [next-down]]]]]
                    [do [next-down]]
                    [do/next [next-down] 'rest]
                    [apply :next-down []]
                    [parse [1] [integer! (next-down)]]
                    [sort/compare [1 2] func [a b] [next-down true]]
                    [make object! [x: next-down]]
                    [replace "a" "a" func [x] [next-down "b"]]
                    [switch 1 [1 [next-down]]]
                    [try [next-down] 1]
                ] [
                    next-down: does body
                    caught: try [next-down]
                    print [first body  either error? caught [caught/id] ["went on"]]
                ]
                print "still going"
                """;
        try (ShippedRunner runner = new ShippedRunner().running(app);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, browser, runner).opensThePage()) {
            operator.waitUntilOutputHas("fifty 50");
            operator.waitUntilOutputHas("still going");

            assertThat(operator.readOutput()).contains("either stack-overflow", "foreach stack-overflow",
                    "loop stack-overflow", "do stack-overflow", "do/next stack-overflow", "apply stack-overflow",
                    "parse stack-overflow", "sort/compare stack-overflow", "make stack-overflow",
                    "replace stack-overflow", "switch stack-overflow", "try went on");
        }
    }
}
