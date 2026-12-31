package dev.jebol.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TheBrowserWorkbenchConnectsToServicesTest {

    @TempDir
    Path scratch;

    private TheDevtoolsApp page;

    @BeforeEach
    void startBrowserWorkbench() {
        page = TheDevtoolsApp.copiedInto(scratch);
        page.answerTo("system/options/data: %/data/");
        page.load("window.reb");
        page.answerTo("open-window/browser none none");
    }

    @Test
    @DisplayName("a malformed service URL is explained beside the field and does not enter history")
    void refusesAnAddressButKeepsTheField() {
        assertThat(page.answerTo("""
                set-face face-of 'service-url "https://workbench-host/"
                press 'connect-service
                reduce [get-face face-of 'service-url get-face face-of 'connection-status browser-connections/addresses]
                """)).isEqualTo("""
                ["https://workbench-host/" "Enter a ws:// or wss:// service URL." []]""");
    }

    @Test
    @DisplayName("only the site's own default route can be chosen without an owner key")
    void usesTheSecureOriginForTheDefaultRoute() {
        assertThat(page.answerTo("""
                browser-connections/use-page-origin "https://workbench-host:8443"
                owner-link/connect: func [/at address [url!]] [
                    attempted: address
                    "The service refused the connection."
                ]
                connect-to-service/at browser-connections/host-address
                reduce [
                    attempted
                    get-face face-of 'service-url
                    form get-face face-of 'connection-status
                    browser-connections/addresses
                    browser-connections/with-key "wss://other-host:8443/jebol-service/"
                ]
                """)).isEqualTo("""
                [wss://workbench-host:8443/jebol-service/ "" "The service refused the connection." [] "Enter the owner key at the end of the service URL."]""");
    }

    @Test
    @DisplayName("choosing a recent app uses the service connection and reports a lost connection")
    void asksTheServiceWhenARecentAppIsChosen() {
        assertThat(page.answerTo("""
                receive-message [recent-apps [[%/notes/ "Notes"]]]
                choose-row 'recent 1
                do-face first select face-of 'recent 'faces
                reduce [get-face face-of 'notice workbench/opening?]
                """)).isEqualTo("""
                ["The dev tools' service is disconnected." #(false)]""");
    }

    @Test
    @DisplayName("switching service address clears the previous app and its pending replies")
    void clearsThePreviousService() {
        assertThat(page.answerTo("""
                workbench/folder: %/old-app/
                workbench/file: %main.reb
                workbench/files: [%main.reb]
                workbench/answer: [7 succeeded]
                put workbench/pending 8 [read-file %/old-app/ none]
                service-folders/rows: [[%old-app/ app "Old app"]]
                set-face face-of 'service-url "https://workbench-host/"
                press 'connect-service
                all [
                    none? workbench/folder
                    none? workbench/file
                    empty? workbench/files
                    none? workbench/answer
                    empty? workbench/pending
                    empty? service-folders/rows
                    workbench/page = 'start
                    equal? get-face face-of 'app-name "JEBOL"
                ]
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("history remembers successful endpoints once, newest first, and a new page asks for the key")
    void keepsOnlyTheAddressesAcrossPages() {
        assertThat(page.answerTo("""
                first-address: "wss://workbench-host.tailnet.ts.net/workbench/"
                second-address: "ws://localhost:8080/"
                key: copy "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
                browser-connections/remember first-address key
                browser-connections/remember second-address key
                browser-connections/remember first-address key
                can-reuse: url? third browser-connections/with-key first-address
                saved: read/string browser-connections/file
                clear browser-connections/keys
                clear browser-connections/addresses
                browser-connections/load-history
                show-service-history
                choose-row 'service-history 1
                do-face first select face-of 'service-history 'faces
                press 'connect-service
                reduce [
                    browser-connections/addresses
                    can-reuse
                    none? find saved key
                    get-face face-of 'service-url
                    get-face face-of 'connection-status
                ]
                """)).isEqualTo("""
                [["wss://workbench-host.tailnet.ts.net/workbench/" "ws://localhost:8080/"] #(true) #(true) "wss://workbench-host.tailnet.ts.net/workbench/" "Enter the owner key at the end of the service URL."]""");
    }
}
