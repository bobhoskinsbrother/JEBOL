package dev.jebol.suite;

import dev.jebol.adapter.host.JavaCertificateAuthority;
import dev.jebol.application.CarriedFixtures;
import dev.jebol.application.TestThreads;
import dev.jebol.domain.host.CertificateAuthority;
import dev.jebol.domain.host.NetworkPort;
import dev.jebol.tls.Ipv4Loopback;
import dev.jebol.tls.TestCertificates;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

final class SitesTheSuiteReads {

    private static final String GITHUB = "github.com";
    private static final String GITHUB_FILES = "raw.githubusercontent.com";
    private static final String HTTPBIN = "httpbin.org";
    private static final Map<String, String> ADDRESSES =
            Map.of(GITHUB, "192.0.2.1", GITHUB_FILES, "192.0.2.2", HTTPBIN, "192.0.2.3");

    private static final String LINKED_FILES = "/Oldes/Rebol3/raw/master/src/tests/units/files/";
    private static final String SERVED_FILES = "/Oldes/Rebol3/master/src/tests/units/files/";
    private static final String STATUS = "/status/";
    private static final String NO_HEADERS = "";
    private static final byte[] NO_BODY = new byte[0];

    private static final int HTTP_PORT = 80;
    private static final int HTTPS_PORT = 443;
    private static final int CONNECTIONS_WAITING = 50;
    private static final int READ_TIMEOUT_MILLISECONDS = 20_000;
    private static final char[] NO_PASSWORD = new char[0];
    private static final Instant WHILE_THE_CERTIFICATES_ARE_VALID = Instant.parse("2030-06-01T12:00:00Z");

    private final TestCertificates certificates = new TestCertificates();
    private final ServerSocket plain;
    private final ServerSocket secure;

    SitesTheSuiteReads() {
        try {
            plain = new ServerSocket(0, CONNECTIONS_WAITING, Ipv4Loopback.address());
            secure = secureContext().getServerSocketFactory()
                    .createServerSocket(0, CONNECTIONS_WAITING, Ipv4Loopback.address());
        } catch (IOException | GeneralSecurityException cannotListen) {
            throw new IllegalStateException(cannotListen);
        }
        TestThreads.start(() -> acceptFrom(plain));
        TestThreads.start(() -> acceptFrom(secure));
    }

    NetworkPort reachedThrough(NetworkPort network) {
        return new NetworkOfNamedSites(network, ADDRESSES,
                Map.of(HTTP_PORT, plain.getLocalPort(), HTTPS_PORT, secure.getLocalPort()));
    }

    CertificateAuthority authority() {
        return new JavaCertificateAuthority(certificates.trustOnly("suite-sites-root"),
                Clock.fixed(WHILE_THE_CERTIFICATES_ARE_VALID, ZoneOffset.UTC));
    }

    private SSLContext secureContext() throws IOException, GeneralSecurityException {
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, null);
        store.setKeyEntry("sites", certificates.readTheKey("suite-sites-key", "EC"), NO_PASSWORD,
                new X509Certificate[] {certificates.readTheCertificate("suite-sites")});
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, NO_PASSWORD);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(keys.getKeyManagers(), null, null);
        return context;
    }

    private static void acceptFrom(ServerSocket listening) {
        while (!listening.isClosed()) {
            try {
                Socket client = listening.accept();
                TestThreads.start(() -> serve(client));
            } catch (IOException cannotAccept) {
                throw new UncheckedIOException(cannotAccept);
            }
        }
    }

    private static void serve(Socket client) {
        try (client) {
            client.setSoTimeout(READ_TIMEOUT_MILLISECONDS);
            Request request = Request.read(client.getInputStream());
            OutputStream out = client.getOutputStream();
            out.write(replyTo(request));
            out.flush();
        } catch (IOException clientHasGone) {
            return;
        }
    }

    private static byte[] replyTo(Request request) throws IOException {
        if (request.host().equals(HTTPBIN) && request.path().startsWith(STATUS)) {
            return reply(request.path().substring(STATUS.length()) + " As Asked", NO_HEADERS, NO_BODY);
        }
        if (request.host().equals(GITHUB) && request.path().startsWith(LINKED_FILES)) {
            String moved = "https://" + GITHUB_FILES + SERVED_FILES + request.path().substring(LINKED_FILES.length());
            return reply("302 Found", "Location: " + moved + "\r\n", NO_BODY);
        }
        if (request.host().equals(GITHUB_FILES) && request.path().startsWith(SERVED_FILES)) {
            return replyWithFile(request);
        }
        return reply("404 Not Found", NO_HEADERS, NO_BODY);
    }

    private static byte[] replyWithFile(Request request) throws IOException {
        String name = URLDecoder.decode(request.path().substring(SERVED_FILES.length()), StandardCharsets.UTF_8);
        Path file = CarriedFixtures.directory("rebol-suite/units/files").resolve(name);
        if (!Files.isRegularFile(file)) {
            return reply("404 Not Found", NO_HEADERS, NO_BODY);
        }
        String type = "Content-Type: text/plain; charset=utf-8\r\n";
        byte[] content = Files.readAllBytes(file);
        return request.acceptsGzip()
                ? reply("200 OK", type + "Content-Encoding: gzip\r\n", compress(content))
                : reply("200 OK", type, content);
    }

    private static byte[] compress(byte[] content) throws IOException {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
            gzip.write(content);
        }
        return compressed.toByteArray();
    }

    private static byte[] reply(String status, String headers, byte[] body) throws IOException {
        ByteArrayOutputStream whole = new ByteArrayOutputStream();
        String head = "HTTP/1.1 " + status + "\r\n" + headers
                + "Content-Length: " + body.length + "\r\nConnection: close\r\n\r\n";
        whole.write(head.getBytes(StandardCharsets.US_ASCII));
        whole.write(body);
        return whole.toByteArray();
    }

    private record Request(String host, String path, boolean acceptsGzip) {

        private static final String END_OF_HEAD = "\r\n\r\n";

        static Request read(InputStream in) throws IOException {
            StringBuilder head = new StringBuilder();
            for (int next = in.read(); next != -1; next = in.read()) {
                head.append((char) next);
                if (head.toString().endsWith(END_OF_HEAD)) {
                    return parse(head.toString());
                }
            }
            throw new IOException("the client left before it had asked");
        }

        private static Request parse(String head) {
            return new Request(header(head, "host"), head.split(" ")[1], header(head, "accept-encoding").contains("gzip"));
        }

        private static String header(String head, String name) {
            return head.lines()
                    .filter(line -> line.toLowerCase(Locale.ROOT).startsWith(name + ":"))
                    .map(line -> line.substring(name.length() + 1).trim())
                    .findFirst().orElse("");
        }
    }
}
