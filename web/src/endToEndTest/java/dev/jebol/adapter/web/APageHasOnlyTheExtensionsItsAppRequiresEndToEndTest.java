package dev.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class APageHasOnlyTheExtensionsItsAppRequiresEndToEndTest {

    private static final String IMPORTS_TWO = """
            foreach name [brotli zstd] [
                e: try [import :name]
                print [name either error? e [e/id]['imported]]
            ]
            print "done"
            """;

    private final PageBrowsers browsers;

    APageHasOnlyTheExtensionsItsAppRequiresEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    private static final byte[] REQUIRING_BROTLI = """
            {"files":[],"requires":["brotli"],"entry":"main.reb"}""".getBytes(StandardCharsets.UTF_8);

    private static final byte[] REQUIRING_NONE = """
            {"files":[],"requires":[],"entry":"main.reb"}""".getBytes(StandardCharsets.UTF_8);

    @Test
    @DisplayName("an extension app.json requires is there to import, and one it does not is absent")
    void importsOnlyWhatIsRequired() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(IMPORTS_TWO)
                .servingFile("/app.json", REQUIRING_BROTLI, "application/json");
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {

            operator.waitUntilOutputContains("done");
            assertThat(operator.readOutput()).contains("brotli imported", "zstd cannot-open");
        }
    }

    @Test
    @DisplayName("an app that requires none has none")
    void importsNoneWhenNoneIsRequired() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(IMPORTS_TWO)
                .servingFile("/app.json", REQUIRING_NONE, "application/json");
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {

            operator.waitUntilOutputContains("done");
            assertThat(operator.readOutput()).contains("brotli cannot-open", "zstd cannot-open");
        }
    }

    @Test
    @DisplayName("a site whose app.json says nothing of them, as one built from a plain folder, has them all")
    void importsAllWhenNothingIsSaid() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running(IMPORTS_TWO);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {

            operator.waitUntilOutputContains("done");
            assertThat(operator.readOutput()).contains("brotli imported", "zstd imported");
        }
    }
}
