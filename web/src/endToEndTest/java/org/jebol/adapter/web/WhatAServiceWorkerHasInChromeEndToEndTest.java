package org.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openqa.selenium.JavascriptExecutor;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class WhatAServiceWorkerHasInChromeEndToEndTest {

    private static final String REPORTER = "a-service-worker-that-reports-what-it-has.js";

    private final PageBrowsers browsers;

    WhatAServiceWorkerHasInChromeEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    private static byte[] reporter() throws IOException {
        try (InputStream carried = WhatAServiceWorkerHasInChromeEndToEndTest.class.getResourceAsStream(REPORTER)) {
            return carried.readAllBytes();
        }
    }

    @Test
    @DisplayName("Chrome's service worker loads JEBOL's scripts, has no sync handle for the store but writes it with createWritable, and has the canvas, fonts and digests JEBOL's host uses")
    @SuppressWarnings("unchecked")
    void reportsWhatItHas() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running("""
                print "done"
                """).servingFile("/jebol-service-worker.js", reporter(), "text/javascript");
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputContains("done");
            operator.browser().manage().timeouts().scriptTimeout(Duration.ofSeconds(60));

            Map<String, Object> found = (Map<String, Object>) ((JavascriptExecutor) operator.browser()).executeAsyncScript("""
                    const reported = arguments[arguments.length - 1];
                    navigator.serviceWorker.addEventListener('message', event => {
                      if (event.data && event.data.type === 'report') {
                        reported(event.data.found);
                      }
                    });
                    navigator.serviceWorker.ready.then(registration => registration.active.postMessage('report'));
                    """);

            assertThat(found).containsExactlyInAnyOrderEntriesOf(Map.of(
                    "loadedScripts", "yes",
                    "syncHandle", "no",
                    "writable", "probed",
                    "offscreenCanvas", "yes",
                    "fonts", "yes",
                    "subtle", "yes"));
        }
    }
}
