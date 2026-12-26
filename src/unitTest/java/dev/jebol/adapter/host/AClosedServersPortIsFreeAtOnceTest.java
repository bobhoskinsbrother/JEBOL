package dev.jebol.adapter.host;

import dev.jebol.domain.host.NetworkPort.Listener;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.InetAddress;
import java.net.Socket;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AClosedServersPortIsFreeAtOnceTest {

    private static final int SO_MANY_THAT_MOST_ARE_WAITING = 300;
    private static final int ANY_FREE_PORT = 0;
    private static final String THIS_MACHINE = "127.0.0.1";

    private final JavaSocket network = new JavaSocket(name -> Optional.empty());

    private Listener listenOn(int port) {
        return network.listen(THIS_MACHINE, port, client -> null);
    }

    @Test
    @DisplayName("a server can be opened again on its own port as soon as closing it returns")
    void opensAgainOnItsPort() {
        List<Listener> waitingForClients =
                Stream.generate(() -> listenOn(ANY_FREE_PORT)).limit(SO_MANY_THAT_MOST_ARE_WAITING).toList();

        for (Listener first : waitingForClients) {
            int port = first.localPort();
            first.close();

            Listener second = listenOn(port);
            second.close();
            second.close();
        }
    }

    @Test
    @DisplayName("a server can be closed by what hears its client arrive")
    void closesAsAClientArrives() throws Exception {
        CompletableFuture<Listener> server = new CompletableFuture<>();
        BlockingQueue<Integer> closed = new LinkedBlockingQueue<>();
        server.complete(network.listen(THIS_MACHINE, ANY_FREE_PORT, client -> {
            client.close();
            server.join().close();
            closed.add(server.join().localPort());
            return null;
        }));

        try (Socket client = new Socket(InetAddress.getLoopbackAddress(), server.join().localPort())) {
            assertThat(client.isConnected()).isTrue();
            assertThat(closed.take()).isNotNull();
        }
    }
}
