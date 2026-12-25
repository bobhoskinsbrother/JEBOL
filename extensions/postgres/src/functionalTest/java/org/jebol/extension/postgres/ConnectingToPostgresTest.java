package org.jebol.extension.postgres;

import org.jebol.application.Bounds;
import org.jebol.application.TestThreads;
import org.jebol.domain.host.HostService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPostgres.class)
class ConnectingToPostgresTest {

    private static final int LONGEST_LABEL_OF_A_HOST = 63;
    private static final String ENCRYPTED =
            "SELECT ssl FROM pg_stat_ssl WHERE pid = pg_backend_pid()";

    private final PostgresServer server;

    private final AnInterpreterForPostgres script = AnInterpreterForPostgres.create();

    ConnectingToPostgresTest(PostgresServer server) {
        this.server = server;
    }

    private String url(String signIn, String rest) {
        return "postgres://" + signIn + "@localhost:" + server.port() + rest;
    }

    @Nested
    @DisplayName("open")
    class Opening {

        @Test
        @DisplayName("gives a handle of its own kind")
        void givesHandle() {
            assertThat(script.answerTo("""
                    db: p/open %s
                    reduce [type? db db/type]""".formatted(server.url()))).isEqualTo("[#(handle!) postgres-db]");
        }

        @Test
        @DisplayName("signs in to the database the path names, as the user given")
        void signsIn() {
            script.open(server.url());

            assertThat(script.query("SELECT current_user, current_database()"))
                    .isEqualTo("""
                            ["postgres" "postgres"]""");
        }

        @Test
        @DisplayName("passes the application name and the search path on, and no name of the driver's own")
        void passesOptions() {
            script.open(server.url() + "?application_name=till&search_path=pg_catalog");
            assertThat(script.query("SHOW application_name")).isEqualTo("""
                    ["till"]""");
            assertThat(script.query("SHOW search_path")).isEqualTo("""
                    ["pg_catalog"]""");

            script.open(server.url());
            assertThat(script.query("SHOW application_name")).isEqualTo("""
                    [""]""");
        }

        @Test
        @DisplayName("keeps the server's time zone, through RESET as well")
        void keepsServersTimeZone() {
            script.open(server.url());
            String source = "SELECT source FROM pg_settings WHERE name = 'TimeZone'";

            assertThat(script.query(source)).isEqualTo("""
                    ["configuration file"]""");
            script.answerTo("""
                    p/exec db {SET TimeZone TO 'Asia/Tokyo'; RESET TimeZone}""");
            assertThat(script.query(source)).isEqualTo("""
                    ["configuration file"]""");
        }

        @Test
        @DisplayName("a wrong password is the server's own error, and shows no password")
        void reportsWrongPassword() {
            assertThat(script.failureOf("p/open " + url("postgres:wrong-secret", "/postgres")))
                    .contains("command-fail")
                    .contains("[POSTGRES] 28P01 password authentication failed for user")
                    .doesNotContain("wrong-secret");
        }

        @Test
        @DisplayName("a database that is not there is the server's own error")
        void reportsMissingDatabase() {
            assertThat(script.failureOf("p/open " + url("postgres:password", "/nowhere")))
                    .contains("[POSTGRES] 3D000 database");
        }

        @Test
        @DisplayName("a server that asks for a sign-in the url does not allow is refused")
        void refusesOtherSignIn() {
            assertThat(script.failureOf("p/open " + server.url() + "?auth=cleartext"))
                    .contains("[POSTGRES] 08004");
        }

        @Test
        @DisplayName("a port nothing listens on is named with the real host")
        void reportsRefusedConnection() throws IOException {
            int closed;
            try (ServerSocket taken = new ServerSocket(0)) {
                closed = taken.getLocalPort();
            }

            assertThat(script.failureOf("p/open postgres://localhost:" + closed))
                    .contains("[POSTGRES] 08001 cannot connect to localhost:" + closed);
        }

        @Test
        @DisplayName("a host that does not exist says so, asked for by a name too long for the machine to ask anyone")
        void reportsMissingHost() {
            String missing = "a".repeat(LONGEST_LABEL_OF_A_HOST + 1);

            assertThat(script.failureOf("p/open postgres://" + missing))
                    .contains("[POSTGRES] 08001 cannot connect to " + missing + ":5432: no host of that name");
        }

        @Test
        @DisplayName("a server that never answers is given up after connect-timeout")
        void givesUpOnSilence() throws IOException {
            try (ServerSocket silent = new ServerSocket(0)) {
                assertThat(script.failureOf("p/open postgres://localhost:" + silent.getLocalPort()
                        + "?connect-timeout=1"))
                        .contains("[POSTGRES] 08001 no connection to localhost:" + silent.getLocalPort()
                                + " within 1 seconds");
            }
        }
    }

    @Nested
    @DisplayName("the grant and SECURE")
    class Allowing {

        @Test
        @DisplayName("without the network grant it is no-service")
        void needsTheGrant() {
            AnInterpreterForPostgres ungranted = AnInterpreterForPostgres.bounded(Bounds.standard());

            assertThat(ungranted.failureOf("p/open " + server.url())).isEqualTo("[no-service network]");
        }

        @Test
        @DisplayName("SECURE is asked about the url without its password")
        void hidesPasswordFromSecure() {
            script.answerTo("secure [net throw]");

            assertThat(script.failureOf("p/open " + server.url()))
                    .isEqualTo("[security postgres://postgres@localhost:" + server.port() + "/postgres]");
        }
    }

    @Nested
    @DisplayName("TLS")
    class Encrypting {

        @Test
        @DisplayName("without sslmode the connection is plain")
        void isPlainByDefault() {
            script.open(server.url());

            assertThat(script.query(ENCRYPTED)).isEqualTo("[#(false)]");
        }

        @Test
        @DisplayName("require and prefer encrypt, keeping the server's time zone")
        void encrypts() {
            for (String mode : new String[]{"require", "prefer"}) {
                script.open(server.url() + "?sslmode=" + mode);

                assertThat(script.query(ENCRYPTED)).isEqualTo("[#(true)]");
                assertThat(script.query("SELECT source FROM pg_settings WHERE name = 'TimeZone'")).isEqualTo("""
                        ["configuration file"]""");
            }
        }

        @Test
        @DisplayName("a certificate no authority vouches for is refused, by prefer as well")
        void refusesStranger() {
            AnInterpreterForPostgres stranger = AnInterpreterForPostgres.trusting("stranger-root");

            for (String mode : new String[]{"require", "prefer"}) {
                assertThat(stranger.failureOf("p/open " + server.url() + "?sslmode=" + mode))
                        .contains("[POSTGRES] 08001 no trusted authority vouches for localhost");
            }
        }

        @Test
        @DisplayName("without the certificates grant it is no-service")
        void needsTheCertificatesGrant() {
            AnInterpreterForPostgres ungranted = AnInterpreterForPostgres.bounded(
                    Bounds.standard().grant(HostService.NETWORK));

            assertThat(ungranted.failureOf("p/open " + server.url() + "?sslmode=require"))
                    .isEqualTo("[no-service certificates]");
        }

        @Test
        @DisplayName("a server without TLS is refused by require and used in the clear by prefer")
        void fallsBackOnlyForPrefer() throws IOException {
            try (ServerWithoutTls plain = new ServerWithoutTls(server.port())) {
                String url = "postgres://postgres:password@localhost:" + plain.port() + "/postgres";

                assertThat(script.failureOf("p/open " + url + "?sslmode=require")).contains("[POSTGRES] 08004");
                script.open(url + "?sslmode=prefer");
                assertThat(script.query(ENCRYPTED)).isEqualTo("[#(false)]");
            }
        }
    }

    @Nested
    @DisplayName("info/of and close")
    class DescribingAndClosing {

        @Test
        @DisplayName("info describes the connection without its password")
        void describes() {
            script.open(server.url());

            assertThat(script.answerTo("p/info/of db"))
                    .contains("server: 18.7").contains("host: localhost").contains("database: postgres")
                    .contains("user: postgres").contains("tls: off").contains("transaction: idle")
                    .doesNotContain(PostgresServer.PASSWORD);
        }

        @Test
        @DisplayName("close ends the connection on the server, and closing again does nothing")
        void closes() {
            script.open(server.url() + "?application_name=closing");
            AnInterpreterForPostgres watcher = AnInterpreterForPostgres.openedOn(server);

            assertThat(script.answerTo("""
                    reduce [p/close db  p/close db  'done]""")).endsWith("done]");
            watcher.answerTo("""
                    until [
                        [0] = p/eval db "SELECT count(*) FROM pg_stat_activity WHERE application_name = 'closing'"
                    ]""");
            assertThat(script.failureOf("""
                    p/eval db {SELECT 1}""")).isEqualTo("""
                    [command-fail "[POSTGRES] 08003 The connection is closed!"]""");
        }

        @Test
        @DisplayName("a connection the script left open ends with its interpreter")
        void closesWithItsInterpreter() {
            AnInterpreterForPostgres watcher = AnInterpreterForPostgres.openedOn(server);
            script.open(server.url() + "?application_name=left-open");
            assertThat(watcher.query(
                    "SELECT count(*) FROM pg_stat_activity WHERE application_name = 'left-open'")).isEqualTo("[1]");

            script.interpreter().close();

            watcher.answerTo("""
                    until [
                        [0] = p/eval db "SELECT count(*) FROM pg_stat_activity WHERE application_name = 'left-open'"
                    ]""");
            assertThat(watcher.query(
                    "SELECT count(*) FROM pg_stat_activity WHERE application_name = 'left-open'")).isEqualTo("[0]");
        }

        @Test
        @DisplayName("a connection whose handle nothing holds is closed")
        void closesForgotten() {
            AnInterpreterForPostgres watcher = AnInterpreterForPostgres.openedOn(server);
            script.open(server.url() + "?application_name=forgotten");
            script.answerTo("db: none");

            String left = "[1]";
            while (!left.equals("[0]")) {
                System.gc();
                left = watcher.query(
                        "SELECT count(*) FROM pg_stat_activity WHERE application_name = 'forgotten'");
                assertThat(left).isIn("[0]", "[1]");
            }
        }
    }

    private static final class ServerWithoutTls implements AutoCloseable {

        private static final int SSL_REQUEST_SIZE = 8;

        private static final byte FIRST_OF_SSL_REQUEST_CODE = 0x04;

        private final ServerSocket listening = new ServerSocket(0, 0, InetAddress.getLoopbackAddress());

        private final int realPort;

        ServerWithoutTls(int realPort) throws IOException {
            this.realPort = realPort;
            TestThreads.start(this::serve);
        }

        int port() {
            return listening.getLocalPort();
        }

        private void serve() {
            while (!listening.isClosed()) {
                try {
                    Socket client = listening.accept();
                    TestThreads.start(() -> answer(client));
                } catch (IOException ended) {
                    return;
                }
            }
        }

        private void answer(Socket client) {
            try (client; Socket real = new Socket(InetAddress.getLoopbackAddress(), realPort)) {
                byte[] first = client.getInputStream().readNBytes(SSL_REQUEST_SIZE);
                if (first[SSL_REQUEST_SIZE / 2] == FIRST_OF_SSL_REQUEST_CODE) {
                    client.getOutputStream().write('N');
                    return;
                }
                real.getOutputStream().write(first);
                TestThreads.start(() -> copy(real, client));
                copy(client, real);
            } catch (IOException ended) {
                throw new UncheckedIOException(ended);
            }
        }

        private static void copy(Socket from, Socket to) {
            try (InputStream arriving = from.getInputStream()) {
                arriving.transferTo(to.getOutputStream());
            } catch (IOException ended) {
                return;
            }
        }

        @Override
        public void close() throws IOException {
            listening.close();
        }
    }
}
