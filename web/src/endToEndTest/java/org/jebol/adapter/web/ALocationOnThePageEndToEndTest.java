package org.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(TheSuitesPageBrowsers.class)
class ALocationOnThePageEndToEndTest {

    private final PageBrowsers browsers;

    ALocationOnThePageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @Test
    @DisplayName("read location://fine answers the browser's position, with precision fine")
    void readsThePosition() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                here: read location://fine
                print ["at" here/latitude here/longitude here/accuracy here/precision]
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)
                     .whoseBrowserIsAt(52.5163, 13.3777, 12.0).opensThePage()) {
            operator.waitUntilOutputContains("at 52.5163 13.3777 12.0 fine");
        }
    }

    @Test
    @DisplayName("an open port hears the browser move, with the newest position in port/data")
    void hearsAMove() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                p: open location://
                seen: 0
                p/awake: func [event] [
                    if event/type = 'read [
                        seen: seen + 1
                        print ["moved" p/data/latitude]
                    ]
                    seen >= 2
                ]
                wait [p 30]
                close p
                print "closed"
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)
                     .whoseBrowserIsAt(52.5163, 13.3777, 12.0).opensThePage()) {
            operator.waitUntilOutputContains("moved 52.5163");

            operator.movesTheBrowserTo(48.8584, 2.2945, 10.0);

            operator.waitUntilOutputContains("moved 48.8584");
            operator.waitUntilOutputContains("closed");
        }
    }

    @Test
    @DisplayName("a browser that denies location is the user's refusal, cannot-open")
    void aDenialIsTheUsersRefusal() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                e: try [read location://]
                print [e/id e/arg2]
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)
                     .whoseBrowserIsAt(52.5163, 13.3777, 12.0).whoseBrowserDenies("geolocation").opensThePage()) {
            operator.waitUntilOutputContains("cannot-open the user refused");
        }
    }

    @Test
    @DisplayName("a browser with no position is no-service, saying location is off")
    void noPositionIsNoService() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                e: try [read location://]
                print [e/id find form e "location is off"]
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)
                     .whoseBrowserHasNoPosition().opensThePage()) {
            operator.waitUntilOutputHas("no-service location is off");
        }
    }

    @Test
    @DisplayName("location always is no-service on the web, which has no location in the background")
    void noAlways() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                e: try [open location://fine/always]
                print [e/id e/arg1]
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputContains("no-service location-always");
        }
    }
}
