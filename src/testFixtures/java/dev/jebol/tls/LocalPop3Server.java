package dev.jebol.tls;

import dev.jebol.application.TestThreads;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.List;

public final class LocalPop3Server implements AutoCloseable {

    private static final int READ_TIMEOUT_MILLISECONDS = 20_000;
    private static final char[] NO_PASSWORD = new char[0];

    private final ServerSocket listening;
    private final SSLContext context;
    private final boolean encryptsFromTheStart;
    private final List<String> commandsInTheClear = new ArrayList<>();
    private final List<String> commandsInsideTls = new ArrayList<>();

    public LocalPop3Server(LocalTlsServer.Identity identity, boolean encryptsFromTheStart) {
        this.encryptsFromTheStart = encryptsFromTheStart;
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            store.setKeyEntry("server", identity.key(), NO_PASSWORD, identity.chain().toArray(Certificate[]::new));
            KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keys.init(store, NO_PASSWORD);
            context = SSLContext.getInstance("TLS");
            context.init(keys.getKeyManagers(), null, null);
            listening = new ServerSocket(0, 5, Ipv4Loopback.address());
        } catch (IOException | GeneralSecurityException cannotListen) {
            throw new IllegalStateException(cannotListen);
        }
        TestThreads.start(this::acceptOne);
    }

    public int port() {
        return listening.getLocalPort();
    }

    public synchronized List<String> commandsInTheClear() {
        return List.copyOf(commandsInTheClear);
    }

    public synchronized List<String> commandsInsideTls() {
        return List.copyOf(commandsInsideTls);
    }

    @Override
    public void close() throws IOException {
        listening.close();
    }

    private void acceptOne() {
        try (Socket plain = listening.accept()) {
            plain.setSoTimeout(READ_TIMEOUT_MILLISECONDS);
            if (encryptsFromTheStart) {
                try (SSLSocket secure = encrypt(plain)) {
                    say(secure, "+OK ready");
                    converse(secure, commandsInsideTls);
                }
                return;
            }
            say(plain, "+OK ready");
            if (converse(plain, commandsInTheClear)) {
                try (SSLSocket secure = encrypt(plain)) {
                    converse(secure, commandsInsideTls);
                }
            }
        } catch (IOException theClientLeft) {
            return;
        }
    }

    private SSLSocket encrypt(Socket plain) throws IOException {
        SSLSocket secure = (SSLSocket) context.getSocketFactory()
                .createSocket(plain, plain.getInetAddress().getHostAddress(), plain.getPort(), false);
        secure.setUseClientMode(false);
        secure.startHandshake();
        return secure;
    }

    private boolean converse(Socket client, List<String> commands) throws IOException {
        BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
        String line;
        while ((line = in.readLine()) != null) {
            synchronized (this) {
                commands.add(line);
            }
            say(client, replyTo(line, client instanceof SSLSocket));
            if (line.equals("STLS")) {
                return true;
            }
        }
        return false;
    }

    private static String replyTo(String line, boolean encrypted) {
        return switch (line) {
            case "CAPA" -> encrypted ? "+OK\r\nSASL PLAIN\r\n." : "+OK\r\nSASL PLAIN\r\nSTLS\r\n.";
            case "AUTH PLAIN" -> "+ ";
            case "STAT" -> "+OK 2 320";
            case "RETR 1" -> "+OK 14 octets\r\nSubject: hi\r\n\r\nhello\r\n.";
            default -> "+OK";
        };
    }

    private static void say(Socket client, String reply) throws IOException {
        client.getOutputStream().write((reply + "\r\n").getBytes(StandardCharsets.US_ASCII));
        client.getOutputStream().flush();
    }
}
