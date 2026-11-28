package org.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class AScheduledJobOnAPageEndToEndTest {

    private static final byte[] APP_WITH_A_JOB = """
            {"files":["sync.reb"],"entry":"main.reb"}""".getBytes(StandardCharsets.UTF_8);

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
    @DisplayName("a job that fires while its page is open runs its script in the page, with the app's words")
    void aFiringReachesTheOpenPage() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running("""
                greeting: "the job ran in the page"
                scheduled-job 'sync [every 12 hours] %sync.reb
                print "scheduled"
                wait [system/ports/event 120]
                """).servingFile("/app.json", APP_WITH_A_JOB, "application/json")
                .servingFile("/sync.reb", """
                        REBOL []
                        print greeting
                        """.getBytes(StandardCharsets.UTF_8), "text/plain; charset=utf-8");
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputContains("scheduled");

            operator.firesThePeriodicSync(operator.readThePeriodicSyncTags().getFirst());
            operator.waitUntilOutputContains("the job ran in the page");

            assertThat(operator.countOutputLinesSaying("the job ran in the page")).isOne();
        }
    }

    @Test
    @DisplayName("a job that fires with no page open runs its script in the service worker, and a page opened later reads what it stored")
    void aFiringWithNoPageRunsInTheServiceWorker() throws Exception {
        CountDownLatch ran = new CountDownLatch(1);
        try (ShippedRunner runner = new ShippedRunner().running("""
                scheduled-job 'sync [every 12 hours] %sync.reb
                print "scheduled"
                """).servingFile("/app.json", APP_WITH_A_JOB, "application/json");
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            runner.servingFile("/sync.reb", ("""
                    REBOL []
                    write %synced.txt "the job ran with no page"
                    read THE-ORIGIN/ran
                    """.replace("THE-ORIGIN", runner.origin())).getBytes(StandardCharsets.UTF_8),
                            "text/plain; charset=utf-8")
                    .serving("/ran", exchange -> {
                        runner.respond(exchange, "ran".getBytes(StandardCharsets.UTF_8), "text/plain", 200);
                        ran.countDown();
                    });
            operator.waitUntilOutputContains("scheduled");
            String tag = operator.readThePeriodicSyncTags().getFirst();

            operator.leavesTheOrigin();
            operator.firesThePeriodicSync(tag);

            assertThat(ran.await(120, TimeUnit.SECONDS))
                    .as(() -> "the job's script ran; the service worker said " + operator.readTheServiceWorkersConsole())
                    .isTrue();
            runner.running("""
                    print read/string %synced.txt
                    print "done"
                    """);
            operator.returnsToThePage();
            operator.waitUntilOutputContains("done");
            assertThat(operator.readOutput()).contains("the job ran with no page");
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
