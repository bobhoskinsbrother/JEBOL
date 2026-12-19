package org.jebol.extension.postgres;

import org.jebol.application.Bounds;
import org.jebol.application.Conclusion;
import org.jebol.application.TestThreads;
import org.jebol.domain.host.HostService;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_LINUX,
        because = "the server is a Docker container, and only the Linux test machines have Docker")
@ExtendWith(TheSuitesPostgres.class)
class StoppingAPostgresQueryTest {

    private static final String SLEEP = "p/eval db {SELECT 'asleep', pg_sleep(600)}";

    private final PostgresServer server;

    private final AnInterpreterForPostgres script = AnInterpreterForPostgres.bounded(Bounds.standard()
            .withoutTimeLimit().grant(HostService.NETWORK));

    StoppingAPostgresQueryTest(PostgresServer server) {
        this.server = server;
    }

    private Conclusion stopWhileAsleep(Consumer<AnInterpreterForPostgres> stopping) {
        script.open(server.url() + "?application_name=stopping");
        AnInterpreterForPostgres watcher = AnInterpreterForPostgres.openedOn(server);
        TestThreads.start(() -> {
            awaitSleepers(watcher, 1);
            stopping.accept(script);
        });
        Conclusion conclusion = script.run("try [" + SLEEP + "] 'carried-on").conclusion();
        awaitSleepers(watcher, 0);
        return conclusion;
    }

    private static void awaitSleepers(AnInterpreterForPostgres watcher, int wanted) {
        String sleepers;
        do {
            sleepers = watcher.query("""
                    SELECT count(*) FROM pg_stat_activity
                    WHERE application_name = 'stopping' AND wait_event = 'PgSleep'""");
            assertThat(sleepers).isIn("[0]", "[1]");
        } while (!sleepers.equals("[" + wanted + "]"));
    }

    @Test
    @DisplayName("Escape halts the script and cancels its query, and the connection goes on")
    void cancelsAtEscape() {
        assertThat(stopWhileAsleep(stopped -> stopped.interpreter().escape())).isEqualTo(Conclusion.HALTED);
        assertThat(script.query("SELECT 1")).isEqualTo("[1]");
    }

    @Test
    @DisplayName("a host that cancels the run cancels the query")
    void cancelsWithTheHost() {
        assertThat(stopWhileAsleep(stopped -> stopped.interpreter().cancel())).isEqualTo(Conclusion.CANCELLED);
    }

    @Test
    @DisplayName("query-timeout cancels the query, raises an error, and the connection goes on")
    void cancelsAtTimeout() {
        script.open(server.url() + "?query-timeout=1");

        assertThat(script.failureOf(SLEEP)).isEqualTo(
                "[command-fail {[POSTGRES] 57014 no answer within 1 seconds, so the query was cancelled}]");
        assertThat(script.query("SELECT 1")).isEqualTo("[1]");
    }

    @Test
    @DisplayName("exec's timeout is the same as eval's")
    void cancelsExecAtTimeout() {
        script.open(server.url() + "?query-timeout=1");

        assertThat(script.failureOf("p/exec db {SELECT 1; SELECT pg_sleep(600)}")).contains("no answer within 1 seconds");
        assertThat(script.query("SELECT 1")).isEqualTo("[1]");
    }
}
