package dev.jebol.domain.eval;

import dev.jebol.domain.eval.watch.PausedRun;
import dev.jebol.domain.eval.watch.PlaceOfBlock;
import dev.jebol.domain.eval.watch.PlacesWaitedAt;
import dev.jebol.domain.eval.watch.RunPoint;
import dev.jebol.domain.eval.watch.RunWatcher;
import dev.jebol.domain.value.BlockStorage;
import dev.jebol.domain.value.ErrorValue;

import java.util.Optional;

final class RunWatch {

    private final Evaluator evaluator;
    private final RunWatcher watcher;
    private final Interruption interruption;
    private final RunPoint point;
    private final PlacesWaitedAt placesWaitedAt;
    private boolean hasComeBackToWait;
    private boolean isHeld;
    private ErrorValue lastErrorTold;
    private Optional<ErrorValue> caughtSinceScriptRan = Optional.empty();

    RunWatch(Evaluator evaluator, RunWatcher watcher, Interruption interruption) {
        this.evaluator = evaluator;
        this.watcher = watcher;
        this.interruption = interruption;
        this.point = new RunPoint(evaluator);
        this.placesWaitedAt = new PlacesWaitedAt(evaluator);
    }

    void beforeValue(BlockStorage running, int position) {
        watcher.listen();
        if (isHeld || running.lineAt(position) <= 0) {
            return;
        }
        caughtSinceScriptRan = Optional.empty();
        point.moveTo(running, position);
        if (watcher.stopsBefore(point)) {
            hold(Optional.empty());
        }
    }

    void waitBegins() {
        if (!isHeld && !evaluator.isInPortAction()) {
            hasComeBackToWait = placesWaitedAt.comesBack();
        }
    }

    void whileWaiting(boolean isEndless) {
        watcher.listen();
        if (!isHeld && watcher.stopsWhileWaiting(isEndless || isBackAtOwnWait())) {
            hold(Optional.empty());
        }
    }

    private boolean isBackAtOwnWait() {
        return hasComeBackToWait && !evaluator.isInPortAction();
    }

    void errorRaised(ErrorValue asItCame, ErrorValue located, boolean isCaught) {
        if (isHeld) {
            return;
        }
        boolean isTold = asItCame == lastErrorTold;
        lastErrorTold = located;
        if (isTold) {
            return;
        }
        if (watcher.stopsAtError(located, isCaught)) {
            hold(Optional.of(located));
        } else if (isCaught && PlaceOfBlock.findIn(located).isPresent()) {
            caughtSinceScriptRan = Optional.of(located);
        }
    }

    void beforeHalt() {
        Optional<ErrorValue> haltedOver = caughtSinceScriptRan;
        caughtSinceScriptRan = Optional.empty();
        haltedOver.filter(error -> !isHeld && watcher.stopsAtError(error, false))
                .ifPresent(error -> hold(Optional.of(error)));
    }

    void hold(Optional<ErrorValue> error) {
        if (isHeld) {
            return;
        }
        isHeld = true;
        try {
            interruption.holdLimitDuring(() -> watcher.hold(new PausedRun(evaluator, error)));
        } finally {
            isHeld = false;
        }
        evaluator.haltIfRunIsOver();
    }
}
