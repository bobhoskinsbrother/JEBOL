package dev.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({"light, material", "dark, material-dark"})
    @DisplayName("an app whose look is material-auto is light or dark as the browser's system prefers")
    void autoFollowsTheBrowser(String preferred, String look) throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running("""
                w: view/no-wait [button {Go}]
                back: first w/pane
                print ["scheme" colour-scheme? back/data/look]
                print "done"
                """).servingFile("/app.json", """
                        {"files":[],"look":"material-auto","entry":"main.reb"}""".getBytes(StandardCharsets.UTF_8),
                        "application/json");
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)
                     .whoseSystemPrefers(preferred).opensThePage()) {

            operator.waitUntilOutputContains("done");
            assertThat(operator.readOutput()).contains("scheme " + preferred + " " + look);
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
