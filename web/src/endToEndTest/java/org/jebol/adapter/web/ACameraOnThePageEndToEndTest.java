package org.jebol.adapter.web;

import org.jebol.application.ColourBars;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class ACameraOnThePageEndToEndTest {

    private final PageBrowsers browsers;

    ACameraOnThePageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    private static String findLineAfter(AnOperatorAtThePage operator, String marker) {
        return operator.readOutput().stream()
                .filter(line -> line.startsWith(marker))
                .map(line -> line.substring(marker.length()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no line starts " + marker + " in " + operator.readOutput()));
    }

    @Test
    @DisplayName("query lists the browser's camera, and read takes one still of its colour bars at their size")
    void readsAStill() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                cams: query camera:// 'devices
                print ["cameras" length? cams cams/1/id cams/1/facing]
                shot: read camera://
                print ["size" shot/size]
                print ["bars" mold %s]
                """.formatted(ChromesFakeCamera.BARS.sampleBarCentresInRebol("shot")));
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputHas("bars ");
            assertThat(operator.readOutput()).contains("cameras 1 1 external", "size 640x480");
            ColourBars.assertBars(findLineAfter(operator, "bars "));
        }
    }

    @Test
    @DisplayName("Firefox's own fake camera is listed and read as an opaque still through the same page code")
    void readsAStillInFirefox() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                cams: query camera:// 'devices
                print ["cameras" length? cams]
                shot: read camera://
                print ["still" image? shot shot/size/x > 0 shot/size/y > 0 shot/1/4]
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "firefox", runner).opensThePage()) {
            operator.waitUntilOutputHas("still ");
            assertThat(operator.readOutput()).contains("cameras 1", "still true true true 255");
        }
    }

    @Test
    @DisplayName("an open port hears frames as read events, says the size it gives, and copy takes the newest")
    void streams() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                frames: 0
                cam: open camera://
                cam/awake: func [event] [if event/type = 'read [frames: frames + 1] frames >= 3]
                wait [cam 20]
                print ["frames" frames >= 3 "size" query cam 'size]
                shot: copy cam
                print ["bars" mold %s]
                close cam
                print ["closed" open? cam]
                """.formatted(ChromesFakeCamera.BARS.sampleBarCentresInRebol("shot")));
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputContains("closed false");
            assertThat(operator.readOutput()).contains("frames true size 640x480");
            ColourBars.assertBars(findLineAfter(operator, "bars "));
        }
    }

    @Test
    @DisplayName("a browser that denies the camera is the user's refusal, cannot-open")
    void denied() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                e: try [read camera://]
                print [e/id e/arg2]
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)
                     .whoseBrowserDenies("camera").opensThePage()) {
            operator.waitUntilOutputContains("cannot-open the user refused");
        }
    }

    @Test
    @DisplayName("a camera number past the last is cannot-open, and a back camera the fake has not got as well")
    void noSuchCamera() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                e: try [read camera://5]
                print ["numbered" e/id e/arg2]
                e: try [read camera://back]
                print ["back" e/id e/arg2]
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputHas("back ");
            assertThat(operator.readOutput()).contains(
                    "numbered cannot-open there is no such camera",
                    "back cannot-open there is no such camera");
        }
    }
}
