package org.jebol.debug;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

final class WaitingRequests<R> {

    private final Optional<EditorsMessages> heardOnThisThread;
    private final Deque<R> waiting = new ArrayDeque<>();

    WaitingRequests(Optional<EditorsMessages> heardOnThisThread) {
        this.heardOnThisThread = heardOnThisThread;
    }

    synchronized void add(R request) {
        waiting.add(request);
        notifyAll();
    }

    synchronized List<R> takeAll() {
        List<R> taken = new ArrayList<>(waiting);
        waiting.clear();
        return taken;
    }

    R take() throws InterruptedException {
        if (heardOnThisThread.isEmpty()) {
            return awaitOneFromAnotherThread();
        }
        R next = poll();
        while (next == null) {
            heardOnThisThread.get().awaitNext();
            next = poll();
        }
        return next;
    }

    private synchronized R awaitOneFromAnotherThread() throws InterruptedException {
        while (waiting.isEmpty()) {
            wait();
        }
        return waiting.remove();
    }

    private synchronized R poll() {
        return waiting.poll();
    }
}
