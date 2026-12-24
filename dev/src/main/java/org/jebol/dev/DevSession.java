package org.jebol.dev;

import org.jebol.adapter.cli.AppRun;
import org.jebol.adapter.cli.AppRun.Ended;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

final class DevSession {

    enum WhenAppEnds {
        AWAIT_CHANGE,
        END_TOO
    }

    private static final String WAITING = " The next change starts it again.";

    private final Supplier<AppRun> prepareRun;
    private final Consumer<String> say;
    private final WhenAppEnds whenAppEnds;
    private final ChangedScripts scripts;
    private Optional<AppRun> underway = Optional.empty();
    private boolean startIsDue = true;
    private boolean stopped;

    DevSession(Supplier<AppRun> prepareRun, Function<String, Optional<String>> findProblem, Consumer<String> say,
               WhenAppEnds whenAppEnds) {
        this.prepareRun = prepareRun;
        this.say = say;
        this.whenAppEnds = whenAppEnds;
        this.scripts = new ChangedScripts(findProblem, say, say, this::startAgain);
    }

    int run() {
        for (Optional<AppRun> next = awaitNextRun(); next.isPresent(); next = awaitNextRun()) {
            Ended ended = next.get().run();
            if (endsWith(ended)) {
                return ended.status();
            }
            describe(ended).ifPresent(how -> say.accept(how + WAITING));
        }
        return 0;
    }

    private boolean endsWith(Ended ended) {
        return switch (ended.ending()) {
            case STOPPED -> false;
            case FAILED -> whenAppEnds == WhenAppEnds.END_TOO;
            case FINISHED, QUIT -> whenAppEnds == WhenAppEnds.END_TOO || ended.showedWindow();
        };
    }

    void filesChanged(List<String> names) {
        scripts.filesChanged(names);
    }

    synchronized void stop() {
        stopped = true;
        endUnderway();
    }

    synchronized void startAgain() {
        startIsDue = true;
        endUnderway();
    }

    private void endUnderway() {
        underway.ifPresent(AppRun::end);
        notifyAll();
    }

    private synchronized Optional<AppRun> awaitNextRun() {
        underway = Optional.empty();
        while (!stopped && underway.isEmpty()) {
            if (startIsDue) {
                startIsDue = false;
                underway = prepareNext();
            } else {
                awaitChange();
            }
        }
        return stopped ? Optional.empty() : underway;
    }

    private Optional<AppRun> prepareNext() {
        try {
            return Optional.of(prepareRun.get());
        } catch (IllegalArgumentException notThere) {
            say.accept(notThere.getMessage());
            return Optional.empty();
        }
    }

    private void awaitChange() {
        try {
            wait();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            stopped = true;
        }
    }

    private static Optional<String> describe(Ended ended) {
        return switch (ended.ending()) {
            case FAILED -> Optional.of("The app stopped at an error.");
            case FINISHED -> Optional.of("The app has ended.");
            case QUIT -> Optional.of(ended.status() == 0
                    ? "The app quit."
                    : "The app quit with status " + ended.status() + ".");
            case STOPPED -> Optional.empty();
        };
    }
}
