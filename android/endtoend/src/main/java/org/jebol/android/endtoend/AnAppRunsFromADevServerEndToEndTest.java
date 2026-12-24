package org.jebol.android.endtoend;

import androidx.test.uiautomator.By;
import androidx.test.uiautomator.Until;

import org.jebol.android.fixtures.StandInDevServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(180)
class AnAppRunsFromADevServerEndToEndTest {

    private static final Duration PATIENCE = Duration.ofSeconds(30);
    private static final Duration TO_START_IN_THE_BACKGROUND = Duration.ofSeconds(90);
    private static final String PROBLEM = "main.reb:does-not-load";

    private final StandInDevServer server = new StandInDevServer();

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    @DisplayName("the app runs from the server's files, and a restart runs the changed ones with what the last run saved")
    void runsTheServersFiles() {
        server.giveApp(Map.of("words.txt", "first", "main.reb", """
                write %saved-by-the-first.txt "kept"
                print rejoin ["words " read/string %words.txt]
                do-events
                """));
        TheApp app = TheApp.launchedAfreshFromDevServer(server.port());
        assertThat(app.waitForLineStarting("words ", PATIENCE)).isEqualTo("words first");

        server.giveApp(Map.of("words.txt", "second", "main.reb", """
                print rejoin ["saved " read/string %saved-by-the-first.txt]
                delete %saved-by-the-first.txt
                print rejoin ["words " read/string %words.txt]
                do-events
                """));
        app.restartFromDevServer(server.port());

        assertThat(app.waitForLineStarting("saved ", PATIENCE)).isEqualTo("saved kept");
        assertThat(app.waitForLineStarting("words ", PATIENCE)).isEqualTo("words second");
        assertThat(app.printedAsErrors()).isEmpty();
    }

    @Test
    @DisplayName("a problem is shown over the app, which runs on, and a restart takes it away")
    void showsAProblem() {
        server.giveApp(Map.of("main.reb", """
                print "running"
                do-events
                """));
        TheApp app = TheApp.launchedAfreshFromDevServer(server.port());
        app.waitForLineStarting("running", PATIENCE);

        app.tellOfProblem(PROBLEM);

        assertThat(app.device().wait(Until.hasObject(By.text(PROBLEM)), PATIENCE.toMillis()))
                .as("the problem is on the screen").isTrue();
        assertThat(app.isProcessAlive()).isTrue();

        app.restartFromDevServer(server.port());

        app.waitForLineStarting("running", PATIENCE);
        assertThat(app.device().wait(Until.gone(By.text(PROBLEM)), PATIENCE.toMillis()))
                .as("the problem has gone").isTrue();
    }

    @Test
    @DisplayName("a scheduled-job that fires while the app is closed runs the script last fetched, with no server there")
    void runsAFetchedScriptWhenItsJobFires() {
        server.giveApp(Map.of("sync.reb", """
                print "the fetched script ran"
                cancel 'sync
                """, "main.reb", """
                scheduled-job 'sync [every 15 minutes] %sync.reb
                print "scheduled"
                do-events
                """));
        TheApp app = TheApp.launchedAfreshFromDevServer(server.port());
        app.waitForLineStarting("scheduled", PATIENCE);
        server.close();
        app.leaveAndEndProcess(PATIENCE);

        app.fireScheduledJob("sync");

        app.waitUntilProcessRuns(PATIENCE);
        app.waitForLineStarting("the fetched script ran", TO_START_IN_THE_BACKGROUND);
        assertThat(app.printedAsErrors()).isEmpty();
    }

    @Test
    @DisplayName("with no server there it is the app that was installed")
    void runsWhatItCarries() {
        server.close();

        TheApp app = TheApp.launchedAfreshFromDevServer(server.port());

        app.waitForLineStarting("no dev server is there, so this is the app that was installed", PATIENCE);
        assertThat(app.printedAsErrors()).isEmpty();
    }

    @Test
    @DisplayName("an app opened anew while it was still being fetched runs once, as it was opened last")
    void runsOnce() throws InterruptedException {
        server.giveApp(Map.of("main.reb", """
                print "from the server"
                do-events
                """));
        server.holdAnswers();
        TheApp app = TheApp.launchedAfreshFromDevServer(server.port());
        server.awaitFirstAsking();

        app.openAnewInItsProcess("""
                print "opened last"
                do-events
                """);
        app.waitForLineStarting("opened last", PATIENCE);
        server.releaseAnswers();

        app.waitUntilNoInterpreterRuns(PATIENCE);
        assertThat(app.printed()).doesNotContain("from the server");
    }
}
