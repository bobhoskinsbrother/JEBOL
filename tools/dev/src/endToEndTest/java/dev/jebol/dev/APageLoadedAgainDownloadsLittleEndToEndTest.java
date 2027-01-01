package dev.jebol.dev;

import dev.jebol.adapter.web.AnOperatorAtThePage;
import dev.jebol.adapter.web.PageBrowsers;
import dev.jebol.adapter.web.TheSuitesPageBrowsers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(180)
@ExtendWith(TheSuitesPageBrowsers.class)
class APageLoadedAgainDownloadsLittleEndToEndTest {

    private static final Path WEB_BUILD = Path.of(System.getProperty("jebol.webBuild", "build/generated/teavm/wasm-gc"));
    private static final String PROGRAM = "jebol-web.wasm";

    @TempDir
    Path directory;

    private final PageBrowsers browsers;
    private DevServer server;
    private CountingRelay relay;

    APageLoadedAgainDownloadsLittleEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @BeforeEach
    void serve() throws IOException {
        Path site = Files.createDirectories(directory.resolve("site"));
        try (Stream<Path> built = Files.list(WEB_BUILD)) {
            for (Path file : built.filter(Files::isRegularFile).toList()) {
                Files.copy(file, site.resolve(file.getFileName()));
            }
        }
        Files.copy(Path.of(System.getProperty("jebol.webPage")), site.resolve("index.html"));
        Files.writeString(site.resolve("app.json"), """
                {"files":["main.reb"],"look":"material","requires":[],"entry":"main.reb"}""");
        Path tests = Files.createDirectories(directory.resolve("app/tests"));
        Files.writeString(tests.resolve("never-read.reb"), "Rebol []");
        Files.writeString(tests.resolve("shared.reb"), "Rebol [] shared: {read when asked for}");
        Files.writeString(directory.resolve("app/app.reb"), "title: {Notes}");
        Files.writeString(directory.resolve("app/main.reb"), """
                Rebol []
                print ["tests" read %tests/]
                do %tests/shared.reb
                print shared
                """);
        server = DevServer.servePage(directory.resolve("app"), site, 0);
        relay = CountingRelay.to(server.port());
        server.allowPhonesPort(relay.port());
    }

    @AfterEach
    void stop() throws IOException {
        relay.close();
        server.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"chrome", "firefox"})
    @DisplayName("the program is downloaded compressed, what the browser kept is not sent again, and a file of the tests is fetched only when a script reads it")
    void downloadsLittle(String browser) throws Exception {
        long program = Files.size(WEB_BUILD.resolve(PROGRAM));

        try (AnOperatorAtThePage operator =
                     new AnOperatorAtThePage(browsers, browser, "http://127.0.0.1:" + relay.port() + "/").opensThePage()) {
            operator.waitUntilOutputContains("read when asked for");
            assertThat(operator.readOutput()).contains("tests never-read.reb shared.reb");
            long first = relay.countGiven();
            assertThat(first).isBetween(program / 10, program / 2);
            assertThat(relay.everythingAsked()).contains(PROGRAM, "tests/shared.reb").doesNotContain("never-read.reb");

            relay.startCountingAgain();
            operator.browser().navigate().refresh();
            operator.waitUntilOutputContains("read when asked for");

            assertThat(relay.countGiven()).isLessThan(first);
            assertThat(relay.everythingAsked()).contains("If-None-Match: ").doesNotContain("never-read.reb");
        }
    }
}
