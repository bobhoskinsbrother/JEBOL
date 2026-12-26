package dev.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.file.Path;

@ExtendWith(TheSuitesPageBrowsers.class)
class ACoreAppRunsInABrowserEndToEndTest {

    private static final Path THE_CORE_MODULE = Path.of(
            System.getProperty("jebol.coreWebBuild", "build/generated/web-core"));

    private final PageBrowsers browsers;

    ACoreAppRunsInABrowserEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @Test
    @DisplayName("the web program without the optional parts starts, says it is Core, and refuses what only Bulk has as an error")
    void startsAndSaysItIsCore() throws IOException {
        try (ShippedRunner runner = new ShippedRunner(THE_CORE_MODULE).running("""
                print ["product" system/product]
                print ["csv" either error? try [import 'csv] ["absent"] ["present"]]
                print ["base 36" either error? try [enbase #{0102} 36] ["absent"] ["present"]]
                print ["base 64" enbase #{0102} 64]
                print ["unpacked" to string! decompress compress "words" 'zlib 'zlib]
                print "all said"
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {

            operator.waitUntilOutputContains("product Core");
            operator.waitUntilOutputContains("csv absent");
            operator.waitUntilOutputContains("base 36 absent");
            operator.waitUntilOutputContains("base 64 AQI=");
            operator.waitUntilOutputContains("unpacked words");
            operator.waitUntilOutputContains("all said");
        }
    }
}
