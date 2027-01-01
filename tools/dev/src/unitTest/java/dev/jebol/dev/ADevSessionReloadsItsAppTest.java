package dev.jebol.dev;

import dev.jebol.adapter.cli.AppRun;
import dev.jebol.adapter.cli.AppRun.Ended;
import dev.jebol.adapter.cli.AppRun.Ending;
import dev.jebol.debug.dap.RunFollower;
import dev.jebol.debug.dap.RunningCopy;
import dev.jebol.dev.DevSession.WhenAppEnds;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(30)
class ADevSessionReloadsItsAppTest {

    private final BlockingQueue<StandInRun> started = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> said = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> followed = new LinkedBlockingQueue<>();
    private final RunFollower follower = new NotingFollower(followed);
    private final Map<String, String> problems = new ConcurrentHashMap<>();
    private Optional<String> refusal = Optional.empty();
    private volatile boolean beginsAtOnce = true;
    private DevSession session;
    private CompletableFuture<Integer> status;

    private final class StandInRun implements AppRun {

        private final CompletableFuture<Ended> ending = new CompletableFuture<>();
        private Runnable begin;

        @Override
        public Ended run(Runnable scriptBegins) {
            if (beginsAtOnce) {
                scriptBegins.run();
            }
            begin = scriptBegins;
            started.add(this);
            return ending.join();
        }

        @Override
        public void end() {
            ending.complete(new Ended(Ending.STOPPED, 0, false));
        }

        private void endWith(Ending how, int withStatus, boolean showedWindow) {
            ending.complete(new Ended(how, withStatus, showedWindow));
        }

        private boolean isStopped() {
            return ending.isDone();
        }
    }

    @BeforeEach
    void start() {
        start(WhenAppEnds.AWAIT_CHANGE);
    }

    private void start(WhenAppEnds whenAppEnds) {
        session = new DevSession(this::prepare, name -> Optional.ofNullable(problems.get(name)), said::add,
                whenAppEnds);
        status = CompletableFuture.supplyAsync(session::run, work -> Thread.ofVirtual().start(work));
    }

    private AppRun prepare() {
        refusal.ifPresent(why -> {
            refusal = Optional.empty();
            throw new IllegalArgumentException(why);
        });
        return new StandInRun();
    }

    @Test
    @DisplayName("a changed file ends the run under way and starts another, saying what changed")
    void startsAgain() throws Exception {
        StandInRun first = started.take();

        session.filesChanged(List.of("main.reb", "words.txt"));

        StandInRun second = started.take();
        assertThat(first.isStopped()).isTrue();
        assertThat(second.isStopped()).isFalse();
        assertThat(said.take()).isEqualTo("changed: main.reb, words.txt");
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("an app whose own script does not load from the start is told about, and starts again once it does")
    void tellsOfAnEntryThatDoesNotLoad() throws Exception {
        StandInRun first = started.take();
        problems.put("main.reb", "** Syntax error: missing");

        session.checkEntry("main.reb");

        assertThat(describeRun().problems()).singleElement().asString().contains("main.reb does not load", "** Syntax error: missing");
        session.filesChanged(List.of("part.reb"));
        assertThat(said.take()).isEqualTo("changed: part.reb");
        assertThat(said.take()).contains("main.reb still does not load");
        assertThat(first.isStopped()).isFalse();

        problems.clear();
        session.filesChanged(List.of("main.reb"));
        started.take();
        assertThat(first.isStopped()).isTrue();
        assertThat(describeRun().problems()).isEmpty();
    }

    @Test
    @DisplayName("a script that does not load leaves the run alone, and nothing is reloaded until it does")
    void leavesTheRunAloneWhileAScriptIsBroken() throws Exception {
        StandInRun first = started.take();

        problems.put("part.reb", "** Syntax error: missing");
        session.filesChanged(List.of("part.reb"));
        assertThat(said.take()).isEqualTo("changed: part.reb");
        assertThat(said.take()).contains("part.reb").contains("** Syntax error: missing");
        session.filesChanged(List.of("main.reb"));
        assertThat(said.take()).isEqualTo("changed: main.reb");
        assertThat(said.take()).contains("part.reb").doesNotContain("Syntax");
        assertThat(first.isStopped()).isFalse();

        problems.clear();
        session.filesChanged(List.of("part.reb"));
        started.take();
        assertThat(first.isStopped()).isTrue();
    }

    @Test
    @DisplayName("a broken script that is gone when another file changes holds up nothing")
    void forgetsABrokenScriptThatIsGone() throws Exception {
        StandInRun first = started.take();
        problems.put("part.reb", "** Syntax error: missing");
        session.filesChanged(List.of("part.reb"));

        problems.clear();
        session.filesChanged(List.of("main.reb"));

        started.take();
        assertThat(first.isStopped()).isTrue();
    }

    @Test
    @DisplayName("an app that failed, and one with no window that ended or quit, wait for the next change")
    void waitsAfterAnEnding() throws Exception {
        started.take().endWith(Ending.FAILED, 1, true);
        assertThat(said.take()).contains("error");
        session.filesChanged(List.of("a"));
        assertThat(said.take()).isEqualTo("changed: a");

        started.take().endWith(Ending.FINISHED, 0, false);
        assertThat(said.take()).contains("ended");
        session.filesChanged(List.of("b"));
        assertThat(said.take()).isEqualTo("changed: b");

        started.take().endWith(Ending.QUIT, 3, false);
        assertThat(said.take()).contains("quit").contains("3");
        session.filesChanged(List.of("c"));
        started.take();
        assertThat(status).isNotDone();
    }

    @Test
    @DisplayName("an app with a window that ended or quit ends the session with its status")
    void endsWithAnAppThatHadAWindow() throws Exception {
        started.take().endWith(Ending.QUIT, 3, true);

        assertThat(status.get()).isEqualTo(3);
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("a session that ends with its app ends however the app does, and still starts it again for a change")
    void endsWithTheApp() throws Exception {
        started.take();
        session.stop();
        for (Ending ending : List.of(Ending.FAILED, Ending.FINISHED, Ending.QUIT)) {
            start(WhenAppEnds.END_TOO);
            started.take();
            session.filesChanged(List.of("a"));
            started.take().endWith(ending, 4, false);
            assertThat(status.get()).isEqualTo(4);
        }
        assertThat(said).containsExactly("changed: a", "changed: a", "changed: a");
    }

    @Test
    @DisplayName("an app asked for again is started again without a change")
    void startsAgainWhenAsked() throws Exception {
        StandInRun first = started.take();

        session.startAgain();

        started.take();
        assertThat(first.isStopped()).isTrue();
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("the operator stopping it ends the run under way and the session, waiting or not")
    void stops() throws Exception {
        StandInRun first = started.take();
        session.stop();
        assertThat(status.get()).isZero();
        assertThat(first.isStopped()).isTrue();

        start();
        started.take().endWith(Ending.FAILED, 1, false);
        said.take();
        session.stop();
        assertThat(status.get()).isZero();
        assertThat(started).isEmpty();
    }

    private record NotingFollower(BlockingQueue<String> noted) implements RunFollower {

        @Override
        public void began(int run) {
            noted.add("began " + run);
        }

        @Override
        public void ended(int run, String how) {
            noted.add("ended " + run + ": " + how);
        }

        @Override
        public void appPrinted(String text) {
            noted.add("printed " + text);
        }
    }

    private RunningCopy describeRun() {
        return session.describeRun(follower);
    }

    @Test
    @DisplayName("whoever follows the runs is told which has the files as they are, and as each begins and ends")
    void runsAreFollowed() throws Exception {
        started.take();
        assertThat(describeRun()).isEqualTo(new RunningCopy(1, true, Optional.empty(), List.of(), true));

        session.filesChanged(List.of("main.reb"));
        assertThat(describeRun().run()).isEqualTo(2);
        started.take().endWith(Ending.QUIT, 3, false);

        assertThat(followed.take()).isEqualTo("began 2");
        assertThat(followed.take()).isEqualTo("ended 2: The app quit with status 3.");
        assertThat(describeRun())
                .isEqualTo(new RunningCopy(2, true, Optional.of("The app quit with status 3."), List.of(), true));
        assertThat(followed).isEmpty();
    }

    @Test
    @DisplayName("a run has not begun while its script waits for a screen, and whoever follows is told when it does")
    void beginsWithItsScript() throws Exception {
        started.take();
        beginsAtOnce = false;
        session.filesChanged(List.of("main.reb"));
        StandInRun second = started.take();
        assertThat(describeRun()).isEqualTo(new RunningCopy(2, false, Optional.empty(), List.of(), true));
        assertThat(followed).isEmpty();

        second.begin.run();

        assertThat(followed.take()).isEqualTo("began 2");
        assertThat(describeRun()).isEqualTo(new RunningCopy(2, true, Optional.empty(), List.of(), true));
    }

    @Test
    @DisplayName("each who follows the runs is told, until it leaves")
    void severalFollow() throws Exception {
        BlockingQueue<String> notedByAnother = new LinkedBlockingQueue<>();
        RunFollower another = new NotingFollower(notedByAnother);
        started.take();
        describeRun();
        session.describeRun(another);

        session.filesChanged(List.of("main.reb"));
        assertThat(followed.take()).isEqualTo("began 2");
        assertThat(notedByAnother.take()).isEqualTo("began 2");
        session.forgetFollower(another);
        started.take().endWith(Ending.QUIT, 3, false);

        assertThat(followed.take()).isEqualTo("ended 2: The app quit with status 3.");
        assertThat(notedByAnother).isEmpty();
    }

    @Test
    @DisplayName("scripts that do not load are named with why, and the run is the one there was")
    void problemsAreTold() throws Exception {
        started.take();
        problems.put("part.reb", "** Syntax error: missing");

        session.filesChanged(List.of("part.reb"));
        session.filesChanged(List.of("main.reb"));

        assertThat(describeRun()).isEqualTo(new RunningCopy(1, true, Optional.empty(),
                List.of("part.reb does not load:\n** Syntax error: missing"), true));
        problems.clear();
        session.filesChanged(List.of("part.reb"));
        assertThat(describeRun().run()).isEqualTo(2);
        assertThat(describeRun().problems()).isEmpty();
    }

    @Test
    @DisplayName("a run that cannot be started has ended, with why")
    void aRunThatCannotStartHasEnded() throws Exception {
        started.take();
        describeRun();
        refusal = Optional.of("there is no gone.reb");

        session.filesChanged(List.of("app.reb"));

        assertThat(followed.take()).isEqualTo("began 2");
        assertThat(followed.take()).isEqualTo("ended 2: there is no gone.reb");
    }

    @Test
    @DisplayName("an app that cannot be started says why, and the next change tries again")
    void saysWhyItCannotStart() throws Exception {
        StandInRun first = started.take();
        refusal = Optional.of("app.reb names the entry gone.reb, which is not there");

        session.filesChanged(List.of("app.reb"));
        assertThat(said.take()).isEqualTo("changed: app.reb");
        assertThat(said.take()).contains("gone.reb");
        assertThat(first.isStopped()).isTrue();

        session.filesChanged(List.of("gone.reb"));
        assertThat(started.take()).isNotNull();
    }
}
