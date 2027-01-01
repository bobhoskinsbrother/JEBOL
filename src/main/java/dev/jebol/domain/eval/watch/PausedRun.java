package dev.jebol.domain.eval.watch;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.ErrorValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class PausedRun {

    private final List<PausedCall> calls;
    private final Optional<ErrorValue> error;

    public PausedRun(Evaluator evaluator, Optional<ErrorValue> error) {
        this.calls = new CallsListed(evaluator).listNewestFirst();
        this.error = error;
    }

    public List<PausedCall> calls() {
        return calls;
    }

    public Optional<ErrorValue> error() {
        return error;
    }

    private static final class CallsListed {

        private final Evaluator evaluator;
        private final List<OpenBlock> open = new ArrayList<>();
        private final List<PausedCall> calls = new ArrayList<>();
        private List<OpenBlock> blocksOfCall = new ArrayList<>();
        private Optional<OpenBlock> place = Optional.empty();
        private int blocksInsidePlace;
        private int outermostWithPlace;

        CallsListed(Evaluator evaluator) {
            this.evaluator = evaluator;
            evaluator.visitOpenBlocksInnermostFirst(open::add);
        }

        List<PausedCall> listNewestFirst() {
            for (int at = 0; at < open.size(); at++) {
                OpenBlock block = open.get(at);
                if (block.hasPlace() && place.isPresent() && isInAnotherCallThanBlocksInside(at)) {
                    endCall(Optional.empty());
                }
                blocksOfCall.add(block);
                if (block.hasPlace()) {
                    outermostWithPlace = at;
                }
                if (place.isEmpty() && block.hasPlace()) {
                    place = Optional.of(block);
                    blocksInsidePlace = at;
                }
                if (OpenBlock.startsCall(open, at)) {
                    endCall(block.bodyOf());
                }
            }
            endCall(Optional.empty());
            return calls;
        }

        private boolean isInAnotherCallThanBlocksInside(int at) {
            return !place.orElseThrow().file().equals(open.get(at).file())
                    || OpenBlock.isRunByLibraryFunctionNotGivenItHere(open, outermostWithPlace, at);
        }

        private void endCall(Optional<Evaluator.OpenCall> function) {
            if (place.isPresent()) {
                calls.add(new PausedCall(evaluator, place.get(), blocksInsidePlace, function, blocksOfCall));
                blocksOfCall = new ArrayList<>();
                place = Optional.empty();
            }
        }
    }
}
