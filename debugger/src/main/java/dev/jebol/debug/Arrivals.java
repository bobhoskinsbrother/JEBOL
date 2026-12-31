package dev.jebol.debug;

import dev.jebol.domain.eval.watch.PausedCall;
import dev.jebol.domain.eval.watch.RunPoint;
import dev.jebol.domain.value.BlockStorage;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.Lists;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

final class Arrivals {

    private final List<Call> outermostFirst = new ArrayList<>();
    private boolean isForgotten;

    boolean note(RunPoint point) {
        if (!isForgotten) {
            return noteNext(point);
        }
        takeCalls(point.listCalls());
        noteNext(point);
        return point.startsLine();
    }

    private boolean noteNext(RunPoint point) {
        int open = point.countCallsOpen();
        while (outermostFirst.size() > open + 1) {
            outermostFirst.remove(outermostFirst.size() - 1);
        }
        while (outermostFirst.size() < open) {
            outermostFirst.add(new Call(Optional.empty()));
        }
        Optional<Context> words = point.findInnermostCall();
        if (outermostFirst.size() == open) {
            outermostFirst.add(new Call(words));
        } else if (!outermostFirst.get(open).words.equals(words)) {
            outermostFirst.set(open, new Call(words));
        }
        return outermostFirst.get(open).arrivesAt(point.file(), point.line(), point.block(), point.position());
    }

    int countFilesAndCalls() {
        return outermostFirst.stream().mapToInt(call -> Math.max(1, call.newestFileFirst.size())).sum();
    }

    void forget() {
        outermostFirst.clear();
        isForgotten = true;
    }

    void takeCalls(List<PausedCall> newestFirst) {
        isForgotten = false;
        List<Call> found = new ArrayList<>();
        found.add(new Call(Optional.empty()));
        for (int at = newestFirst.size() - 1; at >= 0; at--) {
            PausedCall paused = newestFirst.get(at);
            if (paused.functionsWords().isPresent()) {
                found.add(new Call(paused.functionsWords()));
            }
            found.get(found.size() - 1)
                    .arrivesAt(paused.file(), paused.line(), paused.block(), paused.position());
        }
        for (int at = 0; at < Math.min(found.size(), outermostFirst.size()); at++) {
            if (outermostFirst.get(at).isSameAs(found.get(at))) {
                found.set(at, outermostFirst.get(at));
            }
        }
        outermostFirst.clear();
        outermostFirst.addAll(found);
    }

    private static final class Call {

        private final Optional<Context> words;
        private final Deque<PlaceReached> newestFileFirst = new ArrayDeque<>();

        private Call(Optional<Context> words) {
            this.words = words;
        }

        private boolean arrivesAt(String file, int line, BlockStorage block, int position) {
            boolean isOpen = newestFileFirst.stream().anyMatch(reached -> reached.file.equals(file));
            while (isOpen && !newestFileFirst.element().file.equals(file)) {
                newestFileFirst.pop();
            }
            if (!isOpen) {
                newestFileFirst.push(new PlaceReached(file));
            }
            return newestFileFirst.element().arrivesAt(line, block, position);
        }

        private boolean isSameAs(Call other) {
            return words.equals(other.words) && listFiles().equals(other.listFiles());
        }

        private List<String> listFiles() {
            return newestFileFirst.stream().map(reached -> reached.file).collect(Lists.snapshot());
        }
    }

    private static final class PlaceReached {

        private final String file;
        private int line;
        private BlockStorage block;
        private int position;

        private PlaceReached(String file) {
            this.file = file;
        }

        private boolean arrivesAt(int reachedLine, BlockStorage reachedBlock, int reachedPosition) {
            boolean isBack = block == reachedBlock && reachedPosition <= position;
            if (line == reachedLine && !isBack) {
                return false;
            }
            line = reachedLine;
            block = reachedBlock;
            position = reachedPosition;
            return true;
        }
    }
}
