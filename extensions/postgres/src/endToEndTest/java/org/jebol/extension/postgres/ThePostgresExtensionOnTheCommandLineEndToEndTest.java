package org.jebol.extension.postgres;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_LINUX,
        because = "the server is a Docker container, and only the Linux test machines have Docker")
@ExtendWith(TheSuitesPostgres.class)
class ThePostgresExtensionOnTheCommandLineEndToEndTest {

    private static final String MODULES_OF_A_PACKAGED_APP =
            "java.base,java.desktop,java.datatransfer,jdk.httpserver,jdk.charsets,jdk.crypto.ec,java.sql";

    @TempDir
    Path directory;

    private final PostgresServer server;

    ThePostgresExtensionOnTheCommandLineEndToEndTest(PostgresServer server) {
        this.server = server;
    }

    @Test
    @DisplayName("a script queries a real server through the commands and the scheme, and ends by itself")
    void queries() throws Exception {
        ACommandLineRun ran = ACommandLineRun.in(directory).withExtension().script("""
                Rebol []
                p: import 'postgres
                db: p/open %s
                print mold p/eval db [{SELECT $1::int + 1, 'café'} 41]
                pg: open %s
                print mold select write pg "SELECT 2" 'rows
                """.formatted(server.url(), server.url()));

        assertThat(ran.errors()).isEmpty();
        assertThat(ran.out()).containsExactly("""
                [42 "café"]""", """
                ["2"]""");
        assertThat(ran.exit()).isZero();
    }

    @Test
    @DisplayName("it runs on the trimmed runtime that a packaged desktop app has")
    void runsOnTheTrimmedRuntime() throws Exception {
        ACommandLineRun ran = ACommandLineRun.in(directory).withExtension()
                .withJavaOptions("--limit-modules", MODULES_OF_A_PACKAGED_APP).script("""
                        Rebol []
                        p: import 'postgres
                        db: p/open %s
                        print mold p/eval db {SELECT 1, '2026-12-19'::date, x'CAFE'::text}
                        print mold p/eval db [{SELECT $1::numeric} 1.5]
                        e: try [p/eval db {SELEC 1}]
                        print copy/part e/arg1 16
                        p/close db
                        """.formatted(server.url()));

        assertThat(ran.errors()).isEmpty();
        assertThat(ran.out()).containsExactly("""
                [1 19-Dec-2026 "1100101011111110"]""", "[1.5]", "[POSTGRES] 42601");
    }

    @Test
    @DisplayName("no password, service or certificate is taken from the environment or the user's home")
    void readsNoFileAndNoEnvironment() throws Exception {
        Path home = Files.createDirectories(directory.resolve("home"));
        Path passwords = Files.writeString(home.resolve(".pgpass"), "*:*:*:*:" + PostgresServer.PASSWORD + "\n");
        Files.setPosixFilePermissions(passwords,
                PosixFilePermissions.fromString("rw-------"));
        Path services = Files.writeString(home.resolve(".pg_service.conf"),
                "[shop]\nhost=localhost\nport=" + server.port() + "\npassword=" + PostgresServer.PASSWORD + "\n");

        ACommandLineRun ran = ACommandLineRun.in(directory).withExtension()
                .withJavaOptions("-Duser.home=" + home)
                .withEnvironment(Map.of(
                        "PGPASSWORD", PostgresServer.PASSWORD,
                        "PGPASSFILE", passwords.toString(),
                        "PGSERVICEFILE", services.toString(),
                        "PGSERVICE", "shop"))
                .script("""
                        Rebol []
                        p: import 'postgres
                        foreach url [postgres://postgres@localhost:%1$s postgres://localhost:%1$s?service=shop] [
                            e: try [p/open url]
                            print copy/part e/arg1 16
                        ]
                        """.formatted(server.port()));

        assertThat(ran.errors()).isEmpty();
        assertThat(ran.out()).isEqualTo(List.of("[POSTGRES] 28P01", "[POSTGRES] 28P01"));
    }
}
