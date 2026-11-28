package org.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class AScheduledJobInFirefoxEndToEndTest {

    private final PageBrowsers browsers;

    AScheduledJobInFirefoxEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @Test
    @DisplayName("Firefox has no Periodic Background Sync, so scheduled-job, cancel and scheduled give no-service")
    void firefoxGivesNoService() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running("""
                print (select try [scheduled-job 'sync [every 12 hours] %sync.reb] 'id) = 'no-service
                print (select try [cancel 'sync] 'id) = 'no-service
                print (select try [scheduled] 'id) = 'no-service
                print "done"
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "firefox", runner).opensThePage()) {
            operator.waitUntilOutputContains("done");

            assertThat(operator.readOutput()).containsSubsequence("true", "true", "true", "done");
        }
    }
}
