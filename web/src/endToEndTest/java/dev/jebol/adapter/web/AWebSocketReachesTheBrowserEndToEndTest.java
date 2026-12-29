package dev.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class AWebSocketReachesTheBrowserEndToEndTest {

    private final PageBrowsers browsers;

    AWebSocketReachesTheBrowserEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @Test
    @DisplayName("a REBOL script in the page exchanges WebSocket messages and its network policy still applies")
    void exchangesMessages() throws IOException {
        try (ADevToolsTargetThatSpeaksFirst host = new ADevToolsTargetThatSpeaksFirst();
             ShippedRunner runner = new ShippedRunner().running("""
                     result: try [
                         socket: open to url! {%s}
                         next-message: func [channel /local deadline] [
                             read channel
                             deadline: now/precise + 0:00:10
                             while [all [empty? channel/data now/precise < deadline]] [wait [channel 0.1]]
                             take channel/data
                         ]
                         print ["first message" next-message socket]
                         write socket {{"id":7,"method":"Runtime.enable"}}
                         print ["answer" next-message socket]
                         write socket #{0001FEFF}
                         print ["binary answer" mold next-message socket]
                         close socket
                         print either open? socket ["still open"] ["socket closed"]
                         secure [net throw]
                         denied: try [open to url! {%s}]
                         print ["second connection" denied/id]
                         true
                     ]
                     if error? result [print mold result]
                     print "finished the socket test"
                     """.formatted(host.address(), host.address()));
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputContains("finished the socket test");
            assertThat(operator.readOutput()).containsSubsequence(
                    """
                    first message {"method":"Inspector.workerScriptLoaded","params":{}}""",
                    """
                    answer {"id":7,"result":{}}""",
                    "binary answer #{0001FEFF}",
                    "socket closed", "second connection security");
        }
    }
}
