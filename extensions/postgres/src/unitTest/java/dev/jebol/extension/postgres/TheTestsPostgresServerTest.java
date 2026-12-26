package dev.jebol.extension.postgres;

import dev.jebol.application.TestThreads;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.postgresql.util.PSQLException;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Iterator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(TheSuitesPostgres.class)
class TheTestsPostgresServerTest {

    private final PostgresServer server;

    TheTestsPostgresServerTest(PostgresServer server) {
        this.server = server;
    }

    private static String ask(String options, int port, String password, String query) throws SQLException {
        String address = "jdbc:postgresql://localhost:" + port + "/postgres" + options;
        try (Connection connection = DriverManager.getConnection(address, PostgresServer.USER, password);
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(query)) {
            rows.next();
            return rows.getString(1);
        }
    }

    private static String containersNamed(String name) throws IOException {
        Process docker = new ProcessBuilder("docker", "ps", "-a", "-q", "--filter", "name=" + name).start();
        return new String(docker.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
    }

    @Test
    @DisplayName("the server answers a query, in UTF-8")
    void answersQuery() throws SQLException {
        assertThat(ask("", server.port(), PostgresServer.PASSWORD, "SHOW server_encoding")).isEqualTo("UTF8");
    }

    @Test
    @DisplayName("a wrong password is refused, so a test of signing in tests something")
    void refusesWrongPassword() {
        assertThatThrownBy(() -> ask("", server.port(), "nope", "SELECT 1"))
                .isInstanceOfSatisfying(PSQLException.class,
                        refused -> assertThat(refused.getSQLState()).isEqualTo("28P01"));
    }

    @Test
    @DisplayName("its certificate is for localhost and from the tests' own authority")
    void offersTlsTheTestRootVouchesFor(@TempDir Path directory) throws IOException, SQLException {
        Path root = directory.resolve("root.pem");
        try (InputStream pem = getClass().getResourceAsStream("/dev/jebol/tls/test-root.pem")) {
            Files.write(root, pem.readAllBytes());
        }

        assertThat(ask("?sslmode=verify-full&sslrootcert=" + root, server.port(),
                PostgresServer.PASSWORD, "SELECT ssl FROM pg_stat_ssl WHERE pid = pg_backend_pid()")).isEqualTo("t");
    }

    @Test
    @DisplayName("a port answers only when Postgres is behind it, not when something merely accepts and hangs up")
    void knowsWhenItsPortAnswers() throws IOException {
        assertThat(PostgresServer.answers(server.port())).isTrue();
        assertThat(PostgresServer.answers(PostgresServer.findFreePort())).isFalse();
        try (ServerSocket forwarder = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            TestThreads.start(() -> hangUpOnFirstCaller(forwarder));
            assertThat(PostgresServer.answers(forwarder.getLocalPort())).isFalse();
        }
    }

    private static void hangUpOnFirstCaller(ServerSocket forwarder) {
        try {
            forwarder.accept().close();
        } catch (IOException closed) {
            throw new UncheckedIOException(closed);
        }
    }

    @Test
    @DisplayName("closing a server throws its container away")
    void leavesNothingBehind() throws IOException {
        PostgresServer another = new PostgresServer();
        assertThat(containersNamed(another.container())).isNotEmpty();

        another.close();

        assertThat(containersNamed(another.container())).isEmpty();
    }

    @Test
    @DisplayName("a port another program holds is passed over for the next")
    void passesOverTakenPort() throws IOException {
        try (ServerSocket holding = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            int free = PostgresServer.findFreePort();
            Iterator<Integer> ports = List.of(holding.getLocalPort(), free).iterator();
            PostgresServer another = new PostgresServer(ports::next);

            assertThat(another.port()).isEqualTo(free);
            another.close();
        }
    }
}
