package org.jebol.debug;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

final class WaitingRequests<R> {

    private final EditorsMessages messages;
    private final Deque<R> waiting = new ArrayDeque<>();

    WaitingRequests(EditorsMessages messages) {
        this.messages = messages;
    }

    void add(R request) {
        synchronized (this) {
            waiting.add(request);
        }
        messages.noteRequest();
    }

    synchronized List<R> takeAll() {
        List<R> taken = new ArrayList<>(waiting);
        waiting.clear();
        return taken;
    }

    R take() throws InterruptedException {
        R next = poll();
        while (next == null) {
            messages.awaitNext();
            next = poll();
        }
        return next;
    }

    private synchronized R poll() {
        return waiting.poll();
    }
}
