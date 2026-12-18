package org.jebol.tls;

import org.jebol.domain.host.NetworkPort;
import org.jebol.domain.host.RsaServerKey;
import org.jebol.domain.host.WholeConnectionTls;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.RSAPrivateCrtKeySpec;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class HostOpenedTls implements NetworkPort {

    private static final int LONGEST_HANDSHAKE_SECONDS = 30;

    private final NetworkPort network;
    private final WholeConnectionTls transport;
    private final List<AutoCloseable> relays = new ArrayList<>();

    public HostOpenedTls(NetworkPort network, WholeConnectionTls transport) {
        this.network = network;
        this.transport = transport;
    }

    @Override
    public Optional<String> resolveFirstIpv4Address(String hostName) {
        return network.resolveFirstIpv4Address(hostName);
    }

    @Override
    public Optional<String> resolveHostName(String ipv4Address) {
        return network.resolveHostName(ipv4Address);
    }

    @Override
    public String hostName() {
        return network.hostName();
    }

    @Override
    public Optional<String> asciiHostName(String hostName) {
        return network.asciiHostName(hostName);
    }

    @Override
    public boolean allowsCleartextTo(String hostName) {
        return network.allowsCleartextTo(hostName);
    }

    @Override
    public void lookUp(String hostName, Lookup answer) {
        network.lookUp(hostName, answer);
    }

    @Override
    public Listener listen(int portNumber, Accepting accepting) {
        Optional<WholeConnectionTls.ServerIdentity> identity = transport.claimServer(portNumber);
        if (identity.isEmpty()) {
            return network.listen(portNumber, accepting);
        }
        Listener plain = network.listen(0, accepting);
        ServerRelay relay = new ServerRelay(portNumber, identity.get(), plain.localPort());
        relays.add(relay);
        return new Listener() {

            @Override
            public int localPort() {
                return relay.localPort();
            }

            @Override
            public void close() {
                relay.close();
                plain.close();
            }
        };
    }

    @Override
    public Datagrams bindTo(int portNumber) {
        return network.bindTo(portNumber);
    }

    @Override
    public Connection connect(String address, int portNumber, ConnectionEvents events) {
        Optional<WholeConnectionTls.Opening> opening = transport.claimClient(portNumber);
        if (opening.isEmpty()) {
            return network.connect(address, portNumber, events);
        }
        Relay relay = new Relay(address, portNumber, opening.get());
        relays.add(relay);
        return network.connect("127.0.0.1", relay.localPort(), new ConnectedAfterHandshake(events, relay));
    }

    public void closeRelays() throws Exception {
        for (AutoCloseable relay : relays) {
            relay.close();
        }
    }

    private static final class ConnectedAfterHandshake implements ConnectionEvents {

        private final ConnectionEvents events;
        private final Relay relay;

        private ConnectedAfterHandshake(ConnectionEvents events, Relay relay) {
            this.events = events;
            this.relay = relay;
        }

        @Override
        public void connected() {
            relay.awaitHandshake();
            events.connected();
        }

        @Override
        public void arrived(byte[] bytes) {
            events.arrived(bytes);
        }

        @Override
        public void wrote() {
            events.wrote();
        }

        @Override
        public void closed() {
            events.closed();
        }

        @Override
        public void failed(String why) {
            events.failed(why);
        }
    }

    private static final class Relay implements AutoCloseable {

        private final ServerSocket plain;
        private final WholeConnectionTls.Opening opening;
        private final CompletableFuture<Optional<String>> handshake = new CompletableFuture<>();

        private Relay(String address, int portNumber, WholeConnectionTls.Opening opening) {
            this.opening = opening;
            try {
                this.plain = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
            } catch (IOException cannotListen) {
                throw new UncheckedIOException(cannotListen);
            }
            Thread.ofVirtual().start(() -> relay(address, portNumber));
        }

        private int localPort() {
            return plain.getLocalPort();
        }

        private void awaitHandshake() {
            try {
                handshake.get(LONGEST_HANDSHAKE_SECONDS, TimeUnit.SECONDS).ifPresent(opening::reportHandshakeFailure);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                opening.reportHandshakeFailure("interrupted during the handshake");
            } catch (ExecutionException | TimeoutException unfinished) {
                opening.reportHandshakeFailure("the handshake did not finish");
            }
        }

        private void relay(String address, int portNumber) {
            try (Socket script = plain.accept(); SSLSocket server = openSecurely(address, portNumber)) {
                try {
                    server.startHandshake();
                } catch (IOException refused) {
                    handshake.complete(Optional.of(String.valueOf(refused.getMessage())));
                    return;
                }
                handshake.complete(Optional.empty());
                Thread toServer = Thread.ofVirtual().start(() -> copy(script, server));
                copy(server, script);
                toServer.join();
            } catch (IOException | GeneralSecurityException | InterruptedException ended) {
                handshake.complete(Optional.of(String.valueOf(ended.getMessage())));
            }
        }

        private SSLSocket openSecurely(String address, int portNumber) throws IOException, GeneralSecurityException {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[] {new JudgedByTheOpening(opening)}, null);
            SSLSocket socket = (SSLSocket) context.getSocketFactory().createSocket(address, portNumber);
            SSLParameters parameters = socket.getSSLParameters();
            if (!opening.hostName().matches("[0-9.]+")) {
                parameters.setServerNames(List.of(new SNIHostName(opening.hostName())));
            }
            socket.setSSLParameters(parameters);
            return socket;
        }

        static void copy(Socket from, Socket to) {
            try {
                InputStream in = from.getInputStream();
                OutputStream out = to.getOutputStream();
                in.transferTo(out);
                to.shutdownOutput();
            } catch (IOException | UnsupportedOperationException ended) {
                endBoth(from, to);
            }
        }

        private static void endBoth(Socket one, Socket other) {
            try {
                one.close();
                other.close();
            } catch (IOException alreadyEnded) {
                return;
            }
        }

        @Override
        public void close() throws IOException {
            plain.close();
        }
    }

    private static final class ServerRelay implements AutoCloseable {

        private static final char[] NO_PASSWORD = new char[0];

        private final SSLServerSocket secure;
        private final int plainPort;

        private ServerRelay(int portNumber, WholeConnectionTls.ServerIdentity identity, int plainPort) {
            this.plainPort = plainPort;
            try {
                SSLContext context = SSLContext.getInstance("TLS");
                context.init(makeKeyManagers(identity), null, null);
                secure = (SSLServerSocket) context.getServerSocketFactory()
                        .createServerSocket(portNumber, 8, InetAddress.getLoopbackAddress());
            } catch (IOException | GeneralSecurityException unusable) {
                throw new IllegalStateException(unusable);
            }
            Thread.ofVirtual().start(this::acceptEach);
        }

        private int localPort() {
            return secure.getLocalPort();
        }

        private void acceptEach() {
            while (!secure.isClosed()) {
                try {
                    Socket client = secure.accept();
                    Thread.ofVirtual().start(() -> relay(client));
                } catch (IOException closed) {
                    return;
                }
            }
        }

        private void relay(Socket client) {
            try (client; Socket script = new Socket(InetAddress.getLoopbackAddress(), plainPort)) {
                Thread toScript = Thread.ofVirtual().start(() -> Relay.copy(client, script));
                Relay.copy(script, client);
                toScript.join();
            } catch (IOException | InterruptedException ended) {
                return;
            }
        }

        private static KeyManager[] makeKeyManagers(WholeConnectionTls.ServerIdentity identity)
                throws IOException, GeneralSecurityException {
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            List<Certificate> chain = new ArrayList<>();
            for (byte[] encoded : identity.certificateChain()) {
                chain.add(factory.generateCertificate(new ByteArrayInputStream(encoded)));
            }
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            store.setKeyEntry("server", makePrivateKey(identity.key()), NO_PASSWORD, chain.toArray(Certificate[]::new));
            KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keys.init(store, NO_PASSWORD);
            return keys.getKeyManagers();
        }

        private static PrivateKey makePrivateKey(RsaServerKey key) throws GeneralSecurityException {
            BigInteger n = new BigInteger(1, key.modulus());
            BigInteger e = new BigInteger(1, key.publicExponent());
            BigInteger d = new BigInteger(1, key.privateExponent());
            BigInteger p = new BigInteger(1, key.firstPrime());
            BigInteger q = new BigInteger(1, key.secondPrime());
            return KeyFactory.getInstance("RSA").generatePrivate(new RSAPrivateCrtKeySpec(n, e, d, p, q,
                    d.mod(p.subtract(BigInteger.ONE)), d.mod(q.subtract(BigInteger.ONE)), q.modInverse(p)));
        }

        @Override
        public void close() {
            try {
                secure.close();
            } catch (IOException alreadyClosed) {
                return;
            }
        }
    }

    private record JudgedByTheOpening(WholeConnectionTls.Opening opening) implements X509TrustManager {

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            throw new CertificateException("this host is a client");
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            List<byte[]> encoded = new ArrayList<>();
            for (X509Certificate certificate : chain) {
                try {
                    encoded.add(certificate.getEncoded());
                } catch (CertificateEncodingException unreadable) {
                    throw new CertificateException(unreadable);
                }
            }
            if (!opening.judge(encoded)) {
                throw new CertificateException("the host's check refused the chain");
            }
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }
}
