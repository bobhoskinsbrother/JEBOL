package dev.jebol.extension.postgres;

import dev.jebol.application.CommandNetwork;
import dev.jebol.domain.host.CertificateMistrust;
import dev.jebol.domain.host.NetworkPort;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class HostRoute {

    private static final String PROPERTY = "jebol.route";

    private final NetworkPort network;

    private final String host;

    private final int port;

    private final Set<HostSocket> sockets = ConcurrentHashMap.newKeySet();

    private volatile CommandNetwork authorities;

    private volatile boolean encrypted;

    private volatile boolean abandoned;

    private volatile String whyItFailed;

    private volatile RuntimeException raised;

    HostRoute(CommandNetwork reached, String host, int port) {
        this.network = reached.port();
        this.authorities = reached;
        this.host = host;
        this.port = port;
    }

    static HostRoute from(Properties info) {
        return (HostRoute) info.get(PROPERTY);
    }

    void addTo(Properties info) {
        info.put(PROPERTY, this);
    }

    NetworkPort network() {
        return network;
    }

    String host() {
        return host;
    }

    int port() {
        return port;
    }

    boolean isEncrypted() {
        return encrypted;
    }

    void markEncrypted() {
        encrypted = true;
    }

    HostSocket openSocket() throws IOException {
        HostSocket socket = new HostSocket(this);
        sockets.add(socket);
        if (abandoned) {
            socket.close();
            throw new IOException("the connection was given up");
        }
        return socket;
    }

    void forget(HostSocket socket) {
        sockets.remove(socket);
    }

    void whenReadable(Runnable wanted) {
        sockets.forEach(socket -> socket.whenReadable(wanted));
    }

    void forgetWhenReadable() {
        sockets.forEach(HostSocket::forgetWhenReadable);
    }

    void abandon() {
        abandoned = true;
        sockets.forEach(HostSocket::close);
    }

    Optional<CertificateMistrust> judge(List<byte[]> chain) {
        try {
            Optional<CertificateMistrust> mistrust = authorities.judge(host, chain);
            mistrust.ifPresent(why -> whyItFailed = why.explainTo(host));
            return mistrust;
        } catch (RuntimeException refused) {
            raised = refused;
            throw refused;
        }
    }

    void forgetAuthorities() {
        authorities = null;
    }

    void rememberFailure(String why) {
        whyItFailed = "cannot connect to " + host + ":" + port + ": " + why;
    }

    Optional<RuntimeException> explainFailure() {
        return Optional.ofNullable(raised)
                .or(() -> Optional.ofNullable(whyItFailed).map(PostgresFailure::cannotConnect));
    }
}
