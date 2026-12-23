package org.jebol.tls;

import org.jebol.application.TestThreads;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.X509Certificate;

public final class ServerOfOneReply implements AutoCloseable {

    public enum Ending { SESSION_ENDED_CONNECTION_HELD, CONNECTION_CUT }

    private static final char[] NO_PASSWORD = new char[0];
    private static final int READ_TIMEOUT_MILLISECONDS = 20_000;

    private final ServerSocket listening;
    private final SSLContext context;
    private final String reply;
    private final Ending ending;

    public ServerOfOneReply(LocalTlsServer.Identity identity, String reply, Ending ending) {
        this.reply = reply;
        this.ending = ending;
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            store.setKeyEntry("server", identity.key(), NO_PASSWORD, identity.chain().toArray(X509Certificate[]::new));
            KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keys.init(store, NO_PASSWORD);
            context = SSLContext.getInstance("TLS");
            context.init(keys.getKeyManagers(), null, null);
            listening = new ServerSocket(0, 50, Ipv4Loopback.address());
        } catch (IOException | GeneralSecurityException cannotListen) {
            throw new IllegalStateException(cannotListen);
        }
        TestThreads.start(this::serve);
    }

    public int port() {
        return listening.getLocalPort();
    }

    @Override
    public void close() throws IOException {
        listening.close();
    }

    private void serve() {
        try (Socket connection = listening.accept()) {
            connection.setSoTimeout(READ_TIMEOUT_MILLISECONDS);
            SSLSocket secured = (SSLSocket) context.getSocketFactory()
                    .createSocket(connection, null, connection.getPort(), false);
            secured.setUseClientMode(false);
            readRequest(secured.getInputStream());
            secured.getOutputStream().write(reply.getBytes(StandardCharsets.US_ASCII));
            secured.getOutputStream().flush();
            if (ending == Ending.SESSION_ENDED_CONNECTION_HELD) {
                secured.shutdownOutput();
                waitForClientToClose(secured.getInputStream());
            }
        } catch (IOException clientHasGone) {
            return;
        }
    }

    private static void readRequest(InputStream in) throws IOException {
        StringBuilder head = new StringBuilder();
        int next = in.read();
        while (next != -1) {
            head.append((char) next);
            if (head.toString().endsWith("\r\n\r\n")) {
                return;
            }
            next = in.read();
        }
    }

    private static void waitForClientToClose(InputStream in) throws IOException {
        int next = in.read();
        while (next != -1) {
            next = in.read();
        }
    }
}
