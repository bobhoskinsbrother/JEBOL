package dev.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openqa.selenium.TimeoutException;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class ShowingABlockOfDrawingsOnAPageEndToEndTest {

    private static final String TWO_BARS_REDRAWN_ON_A_TIMER = """
            Rebol [title: "Bars"]
            left-bar: make gob! [offset: 20x20 size: 100x100 color: 255.0.0]
            right-bar: make gob! [offset: 220x20 size: 100x100 color: 255.0.0]
            page: make gob! [size: 400x200 color: 255.255.255]
            append page left-bar
            append page right-bar
            view/no-wait page
            print "opened"
            wait 0:00:01
            left-bar/color: 0.0.255
            right-bar/color: 0.128.0
            show reduce [left-bar right-bar]
            print "shown"
            forever [wait 0:00:01]
            """;

    private static final List<String> BLUE_AND_GREEN = List.of("0,0,255", "0,128,0");

    private final PageBrowsers browsers;

    ShowingABlockOfDrawingsOnAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    private static List<String> readBars(AnOperatorAtThePage operator) {
        return List.of(readColourAt(operator, 70), readColourAt(operator, 270));
    }

    private static String readColourAt(AnOperatorAtThePage operator, int across) {
        return (String) operator.runsInThePage("""
                const [red, green, blue] = document.getElementById('screen').getContext('2d')
                    .getImageData(%d * devicePixelRatio, 70 * devicePixelRatio, 1, 1).data;
                return [red, green, blue].join(',');
                """.formatted(across));
    }

    @Test
    @DisplayName("on a page, SHOW of a block repaints both drawings, in an app whose own loop waits on a timer")
    void repaintsBothDrawings() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(TWO_BARS_REDRAWN_ON_A_TIMER);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {

            operator.waitUntilOutputContains("shown");
            try {
                new PageWait(operator.browser(), Duration.ofSeconds(10))
                        .until(page -> readBars(operator).equals(BLUE_AND_GREEN));
            } catch (TimeoutException neverRepainted) {
                assertThat(readBars(operator)).isEqualTo(BLUE_AND_GREEN);
            }
        }
    }
}
