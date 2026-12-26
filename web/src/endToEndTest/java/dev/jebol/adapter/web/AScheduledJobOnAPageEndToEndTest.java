package dev.jebol.adapter.web;

import com.sun.net.httpserver.HttpHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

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
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)) {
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
            operator.opensThePage();
            operator.waitUntilOutputContains("scheduled");
            String tag = operator.readThePeriodicSyncTags().getFirst();

            operator.leavesTheOrigin();
            operator.firesThePeriodicSync(tag);

            assertThat(ran.await(120, TimeUnit.SECONDS))
                    .as(() -> "the job's script ran; " + operator.describeServiceWorker())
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
    @DisplayName("a job that fires while the site has only a page without the app open runs in the service worker")
    void aFiringWithAnotherPageOpenRunsInTheServiceWorker() throws Exception {
        runsInTheServiceWorkerWhen(operator -> operator.opens("/about.html"));
    }

    @Test
    @DisplayName("a job that fires while its page is open and the app's script has ended runs in the service worker")
    void aFiringAfterTheAppEndedRunsInTheServiceWorker() throws Exception {
        runsInTheServiceWorkerWhen(operator -> operator.waitUntilOutputContains("scheduled"));
    }

    @Test
    @DisplayName("a job its running app had not taken when the page was left runs in the service worker")
    void aJobTheAppNeverTookRunsOnceThePageIsLeft() throws Exception {
        CountDownLatch ran = new CountDownLatch(1);
        try (ShippedRunner runner = new ShippedRunner().running("""
                scheduled-job 'sync [every 12 hours] %sync.reb
                print "scheduled"
                wait 120
                """).servingFile("/app.json", APP_WITH_A_JOB, "application/json");
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)) {
            servesAJobThatReads(runner, exchange -> {
                runner.respond(exchange, "ran".getBytes(StandardCharsets.UTF_8), "text/plain", 200);
                ran.countDown();
            });
            operator.opensThePage();
            operator.waitUntilOutputContains("scheduled");

            operator.firesThePeriodicSync(operator.readThePeriodicSyncTags().getFirst());
            operator.leavesTheOrigin();

            assertThat(ran.await(60, TimeUnit.SECONDS))
                    .as(() -> "the job's script ran; " + operator.describeServiceWorker())
                    .isTrue();
        }
    }

    @Test
    @DisplayName("a job cut off by leaving its page is run again in the service worker")
    void aJobCutOffWithItsPageRunsAgain() throws Exception {
        CountDownLatch begun = new CountDownLatch(1);
        CountDownLatch ranAgain = new CountDownLatch(1);
        try (ShippedRunner runner = new ShippedRunner().running("""
                scheduled-job 'sync [every 12 hours] %sync.reb
                print "scheduled"
                wait [system/ports/event 120]
                """).servingFile("/app.json", APP_WITH_A_JOB, "application/json");
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)) {
            servesAJobThatReads(runner, exchange -> {
                if (begun.getCount() > 0) {
                    begun.countDown();
                } else {
                    runner.respond(exchange, "ran".getBytes(StandardCharsets.UTF_8), "text/plain", 200);
                    ranAgain.countDown();
                }
            });
            operator.opensThePage();
            operator.waitUntilOutputContains("scheduled");
            operator.firesThePeriodicSync(operator.readThePeriodicSyncTags().getFirst());
            assertThat(begun.await(60, TimeUnit.SECONDS))
                    .as(() -> "the job began in the page, which shows " + operator.readOutput() + "; "
                            + operator.describeServiceWorker())
                    .isTrue();

            operator.leavesTheOrigin();

            assertThat(ranAgain.await(60, TimeUnit.SECONDS))
                    .as(() -> "the job ran again; " + operator.describeServiceWorker())
                    .isTrue();
        }
    }

    private static void servesAJobThatReads(ShippedRunner runner, HttpHandler answer) {
        runner.servingFile("/sync.reb", """
                REBOL []
                read THE-ORIGIN/ran
                """.replace("THE-ORIGIN", runner.origin()).getBytes(StandardCharsets.UTF_8), "text/plain; charset=utf-8")
                .serving("/ran", answer);
    }

    private void runsInTheServiceWorkerWhen(Consumer<AnOperatorAtThePage> thePageIs) throws Exception {
        CountDownLatch ran = new CountDownLatch(1);
        AtomicInteger runs = new AtomicInteger();
        try (ShippedRunner runner = new ShippedRunner().running("""
                scheduled-job 'sync [every 12 hours] %sync.reb
                print "scheduled"
                """).servingFile("/app.json", APP_WITH_A_JOB, "application/json")
                .servingFile("/about.html", """
                        <!doctype html><title>About</title><p>Not the app</p>
                        """.getBytes(StandardCharsets.UTF_8), "text/html; charset=utf-8");
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)) {
            runner.servingFile("/sync.reb", """
                    REBOL []
                    write %synced.txt "kept"
                    if "kept" = read/string %synced.txt [read THE-ORIGIN/ran]
                    """.replace("THE-ORIGIN", runner.origin()).getBytes(StandardCharsets.UTF_8),
                            "text/plain; charset=utf-8")
                    .serving("/ran", exchange -> {
                        runs.incrementAndGet();
                        runner.respond(exchange, "ran".getBytes(StandardCharsets.UTF_8), "text/plain", 200);
                        ran.countDown();
                    });
            operator.opensThePage();
            operator.waitUntilOutputContains("scheduled");
            String tag = operator.readThePeriodicSyncTags().getFirst();

            thePageIs.accept(operator);
            operator.firesThePeriodicSync(tag);

            assertThat(ran.await(60, TimeUnit.SECONDS))
                    .as(() -> "the job's script ran; " + operator.describeServiceWorker())
                    .isTrue();
            assertThat(runs).hasValue(1);
        }
    }

    @Test
    @DisplayName("Chrome drops a job's event while it takes itself to be offline, and says when it has delivered one")
    void chromeDropsAFiringWhileOffline() throws IOException {
        try (ShippedRunner runner = new ShippedRunner().running("""
                scheduled-job 'sync [every 12 hours] %sync.reb
                print "scheduled"
                wait [system/ports/event 120]
                """).servingFile("/app.json", APP_WITH_A_JOB, "application/json")
                .servingFile("/sync.reb", """
                        REBOL []
                        print "the job ran"
                        """.getBytes(StandardCharsets.UTF_8), "text/plain; charset=utf-8");
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputContains("scheduled");
            String tag = operator.readThePeriodicSyncTags().getFirst();

            operator.takesTheServiceWorkerOffline();
            assertThat(operator.offersThePeriodicSync(tag, Duration.ofSeconds(3))).isFalse();

            operator.bringsTheServiceWorkerOnline();
            operator.firesThePeriodicSync(tag);
            operator.waitUntilOutputContains("the job ran");
            assertThat(operator.countOutputLinesSaying("the job ran")).isOne();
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
