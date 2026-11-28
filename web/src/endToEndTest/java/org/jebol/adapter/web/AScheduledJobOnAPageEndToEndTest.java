package org.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class AScheduledJobOnAPageEndToEndTest {

    private final PageBrowsers browsers;

    AScheduledJobOnAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @Test
    @DisplayName("a scheduled-job is a periodic sync Chrome keeps, listed and cancelled by name")
    void aJobIsAPeriodicSync() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running("""
                print mold scheduled-job 'sync [every 12 hours] %sync.reb
                print mold scheduled
                print cancel 'sync
                print mold scheduled
                print "done"
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputContains("done");

            assertThat(operator.readOutput()).containsSubsequence(
                    "[sync [every 12 hours] %sync.reb]",
                    "[[sync [every 12 hours] %sync.reb]]",
                    "true",
                    "[]");
        }
    }

    @Test
    @DisplayName("an alarm and a foreground-service are not present on a page")
    void aPageHasNoAlarm() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running("""
                print (select try [alarm 'wake [at 07:00] %morning.reb] 'id) = 'no-service
                print (select try [foreground-service {x}] 'id) = 'no-service
                print "done"
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputContains("done");

            assertThat(operator.readOutput()).containsSubsequence("true", "true", "done");
        }
    }
}
