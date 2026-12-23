package org.jebol.adapter.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AServerCarriesOnAfterAFailedAcceptTest {

    private final AcceptLoop loop = new AcceptLoop();

    @Test
    @DisplayName("a client is taken in after others could not be")
    void takesNextClient() {
        List<String> happened = new ArrayList<>();
        loop.run(() -> {
            happened.add("asked");
            if (happened.size() < 4) {
                throw new SocketException("Too many open files");
            }
            happened.add("taken in");
            loop.close();
        });
        assertThat(happened).containsExactly("asked", "asked", "asked", "asked", "taken in");
    }

    @Test
    @DisplayName("closing ends it, whether it waits for a client or for a handle")
    void endsWhenClosed() throws Exception {
        CountDownLatch waiting = new CountDownLatch(1);
        CompletableFuture<Void> closed = new CompletableFuture<>();
        Thread accepting = DaemonThreads.start("accepting", () -> loop.run(() -> {
            waiting.countDown();
            closed.join();
            throw new IOException("Socket closed");
        }));
        waiting.await();
        loop.close();
        closed.complete(null);
        accepting.join();
        assertThat(accepting.isAlive()).isFalse();
    }

    @Test
    @DisplayName("one closed before it began asks for no client")
    void asksNothingOnceClosed() {
        loop.close();
        loop.run(() -> {
            throw new AssertionError("asked for a client");
        });
    }
}
