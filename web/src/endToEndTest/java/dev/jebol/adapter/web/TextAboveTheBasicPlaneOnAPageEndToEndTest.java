package dev.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class TextAboveTheBasicPlaneOnAPageEndToEndTest {

    private final PageBrowsers browsers;

    TextAboveTheBasicPlaneOnAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @Test
    @DisplayName("a character above U+FFFF survives UTF-8 wherever it falls in a string, a 512-character boundary included")
    void survivesUtf8AtEveryPosition() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                emoji: to string! #{F09F9982}
                lost: copy []
                repeat n 1100 [
                    text: append head insert/dup copy "" "a" n emoji
                    if text <> to string! to binary! text [append lost n]
                ]
                print ["lost at" mold lost]
                print "done"
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {

            operator.waitUntilOutputContains("done");

            assertThat(operator.readOutput()).contains("lost at []");
        }
    }
}
