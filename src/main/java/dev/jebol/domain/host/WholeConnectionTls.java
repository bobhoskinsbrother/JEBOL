package dev.jebol.domain.host;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class WholeConnectionTls implements SecureTransport {

    private static final String CANNOT_UPGRADE =
            "this host opens TLS only on a new connection, so it cannot upgrade one already open";
    private static final byte[] NOTHING = new byte[0];

    public interface Opening {

        String hostName();

        boolean judge(List<byte[]> chain);

        void reportHandshakeFailure(String why);
    }

    public record ServerIdentity(List<byte[]> certificateChain, RsaServerKey key) {
    }

    private final List<ClientSession> unclaimed = new ArrayList<>();
    private final Map<Integer, ServerIdentity> preparedServers = new HashMap<>();

    @Override
    public SecureSession startClient(String asciiHostName, int portNumber, ServerCheck check) {
        ClientSession session = new ClientSession(asciiHostName, portNumber, check);
        unclaimed.add(session);
        return session;
    }

    @Override
    public SecureSession startServer(List<byte[]> certificateChain, RsaServerKey key) {
        return new ServerSession();
    }

    @Override
    public void prepareServer(int portNumber, List<byte[]> certificateChain, RsaServerKey key) {
        preparedServers.put(portNumber, new ServerIdentity(List.copyOf(certificateChain), key));
    }

    public Optional<ServerIdentity> claimServer(int portNumber) {
        return Optional.ofNullable(preparedServers.remove(portNumber));
    }

    public Optional<Opening> claimClient(int portNumber) {
        for (ClientSession session : unclaimed) {
            if (session.portNumber == portNumber) {
                unclaimed.remove(session);
                session.claimed = true;
                return Optional.of(session);
            }
        }
        return Optional.empty();
    }

    private static final class ServerSession implements SecureSession {

        @Override
        public Exchange begin() {
            return Exchange.of(NOTHING, NOTHING, State.OPEN);
        }

        @Override
        public Exchange receive(byte[] fromNetwork) {
            return Exchange.of(NOTHING, fromNetwork.clone(), State.OPEN);
        }

        @Override
        public Exchange send(byte[] plaintext) {
            return Exchange.of(plaintext.clone(), NOTHING, State.OPEN);
        }

        @Override
        public Exchange close() {
            return Exchange.of(NOTHING, NOTHING, State.CLOSED);
        }

        @Override
        public Exchange endConnection() {
            return close();
        }
    }

    private final class ClientSession implements SecureSession, Opening {

        private final String hostName;
        private final int portNumber;
        private final ServerCheck check;
        private boolean claimed;
        private Optional<Failure> failure = Optional.empty();

        private ClientSession(String hostName, int portNumber, ServerCheck check) {
            this.hostName = hostName;
            this.portNumber = portNumber;
            this.check = check;
        }

        @Override
        public String hostName() {
            return hostName;
        }

        @Override
        public boolean judge(List<byte[]> chain) {
            Optional<CertificateMistrust> mistrust = check.judge(chain);
            mistrust.ifPresent(why -> failure = Optional.of(new Failure.Mistrusted(why)));
            return mistrust.isEmpty();
        }

        @Override
        public void reportHandshakeFailure(String why) {
            if (failure.isEmpty()) {
                failure = Optional.of(new Failure.Refused(why));
            }
        }

        @Override
        public Exchange begin() {
            if (!claimed) {
                unclaimed.remove(this);
                return Exchange.endedBy(new Failure.Refused(CANNOT_UPGRADE), NOTHING);
            }
            return failure.map(ended -> Exchange.endedBy(ended, NOTHING))
                    .orElseGet(() -> Exchange.of(NOTHING, NOTHING, State.OPEN));
        }

        @Override
        public Exchange receive(byte[] fromNetwork) {
            return Exchange.of(NOTHING, fromNetwork.clone(), State.OPEN);
        }

        @Override
        public Exchange send(byte[] plaintext) {
            return Exchange.of(plaintext.clone(), NOTHING, State.OPEN);
        }

        @Override
        public Exchange close() {
            unclaimed.remove(this);
            return Exchange.of(NOTHING, NOTHING, State.CLOSED);
        }

        @Override
        public Exchange endConnection() {
            return close();
        }
    }
}
