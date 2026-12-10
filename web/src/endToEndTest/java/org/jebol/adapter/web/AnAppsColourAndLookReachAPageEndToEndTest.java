package org.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class AnAppsColourAndLookReachAPageEndToEndTest {

    private static final String SAYS_COLOUR_AND_LOOK = """
            print ["app" system/options/app-colour system/options/app-look]
            print "done"
            """;

    private final PageBrowsers browsers;

    AnAppsColourAndLookReachAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @Test
    @DisplayName("app.json's colour and look reach the page's script as system/options/app-colour and app-look")
    void theColourAndLookReachTheScript() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(SAYS_COLOUR_AND_LOOK)
                .servingFile("/app.json", """
                        {"files":[],"colour":"0.120.215","look":"r3-2010","entry":"main.reb"}""".getBytes(StandardCharsets.UTF_8),
                        "application/json");
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {

            operator.waitUntilOutputContains("done");
            assertThat(operator.readOutput()).contains("app 0.120.215 r3-2010");
        }
    }

    @Test
    @DisplayName("an app.json with neither leaves the page's script none and material")
    void neitherLeavesNoneAndMaterial() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(SAYS_COLOUR_AND_LOOK);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {

            operator.waitUntilOutputContains("done");
            assertThat(operator.readOutput()).contains("app none material");
        }
    }
}
