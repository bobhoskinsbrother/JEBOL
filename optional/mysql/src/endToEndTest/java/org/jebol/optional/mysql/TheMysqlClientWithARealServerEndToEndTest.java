package org.jebol.optional.mysql;

import org.jebol.adapter.host.JavaCertificateAuthority;
import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.jebol.tls.TestCertificates;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "the database server runs in Docker")
class TheMysqlClientWithARealServerEndToEndTest {

    private static final Instant FIXTURE_TIME = Instant.parse("2030-06-01T12:00:00Z");

    private static AMariadbInDocker server;

    private final TestCertificates fixtures = new TestCertificates();
    private final Interpreter interpreter = makeInterpreterTrusting("test-root");

    @BeforeAll
    static void startServer() throws IOException, InterruptedException {
        server = new AMariadbInDocker();
    }

    @AfterAll
    static void stopServer() {
        server.close();
    }

    private Interpreter makeInterpreterTrusting(String authority) {
        return Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withNetwork(AnInterpreter.socket())
                        .withCertificateAuthority(new JavaCertificateAuthority(
                                fixtures.trustOnly(authority), Clock.fixed(FIXTURE_TIME, ZoneOffset.UTC))),
                OutputPort.discard(),
                Bounds.standard()
                        .withTimeLimit(Duration.ofSeconds(120))
                        .grant(HostService.NETWORK)
                        .grant(HostService.CERTIFICATES)
                        .grant(HostService.CLOCK));
    }

    private static String run(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String openingWith(String scheme, String password) {
        return String.format("""
                import 'mysql
                system/options/log/mysql: 0
                db: connect-sql %s://root:%s@localhost:%d/shop
                """, scheme, password, server.port());
    }

    @ParameterizedTest
    @ValueSource(strings = {"mysql", "mysqls"})
    @DisplayName("a script writes every kind of value and reads it back")
    void writesAndReads(String scheme) {
        assertThat(run(interpreter, openingWith(scheme, AMariadbInDocker.PASSWORD) + """
                send-sql db {create or replace table kept (
                    id int primary key, name varchar(200) character set utf8mb4, day date, bytes blob, price decimal(6,2))}
                send-sql db ["insert into kept values (?,?,?,?,?)" 1 "caf^(e9) o'n\\e^/^(1F600) ^(00)" 2026-12-23 #{00FF27} 12.5]
                send-sql db reduce ["insert into kept values (?,?,?,?,?)" 2 none none none none]
                rows: send-sql db "select * from kept order by id"
                close db
                equal? rows compose/deep [
                    [1 "caf^(e9) o'n\\e^/^(1F600) ^(00)" 2026-12-23 #{00FF27} 12.5]
                    [2 (none) (none) (none) (none)]
                ]""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("mysqls encrypts the connection, and mysql does not")
    void encryptsOverMysqls() {
        String cipher = "result: second first send-sql db {show status like 'Ssl_cipher'} close db empty? result";

        assertThat(run(interpreter, openingWith("mysqls", AMariadbInDocker.PASSWORD) + cipher)).isEqualTo("#(false)");
        assertThat(run(interpreter, openingWith("mysql", AMariadbInDocker.PASSWORD) + cipher)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("mysqls refuses a server whose certificate nobody it trusts vouches for")
    void refusesUntrustedServer() {
        assertThat(run(makeInterpreterTrusting("other-host"), String.format("""
                import 'mysql
                system/options/log/mysql: 0
                system/schemes/tls/set-verbose -1
                outcome: try [connect-sql mysqls://root:%s@localhost:%d/shop]
                outcome/arg1""", AMariadbInDocker.PASSWORD, server.port()))).contains("could not be encrypted");
    }

    @Test
    @DisplayName("a wrong password and a bad query are the server's own errors, and the next query is answered")
    void reportsServersErrors() {
        assertThat(run(interpreter, String.format("""
                import 'mysql
                system/options/log/mysql: 0
                failure: try [connect-sql mysql://root:wrong@localhost:%d/shop]
                reduce [failure/type failure/id failure/arg1]""", server.port()))).isEqualTo("[mysql message 1045]");
        assertThat(run(interpreter, openingWith("mysql", AMariadbInDocker.PASSWORD) + """
                failure: try [send-sql db "select nonsense"]
                rows: send-sql db "select 7"
                close db
                reduce [failure/arg1 rows]""")).isEqualTo("[1054 [[7]]]");
    }

    @Test
    @DisplayName("several statements in one query are refused, unless the port's spec allows them")
    void sendsOneStatement() {
        assertThat(run(interpreter, openingWith("mysql", AMariadbInDocker.PASSWORD) + """
                failure: try [send-sql db "select 1; select 2"]
                close db
                failure/arg1""")).isEqualTo("1064");
        assertThat(run(interpreter, String.format("""
                db: make port! mysql://root:%s@localhost:%d/shop
                db/spec/multi-queries: true
                connect-sql db
                rows: send-sql db "select 1; select 2"
                close db
                rows""", AMariadbInDocker.PASSWORD, server.port()))).isEqualTo("[[[1]] [[2]]]");
    }

    @Test
    @DisplayName("a quote cannot end its string when the server takes a backslash as it is")
    void quotesForServersMode() {
        assertThat(run(interpreter, openingWith("mysql", AMariadbInDocker.PASSWORD) + """
                send-sql db {set sql_mode='NO_BACKSLASH_ESCAPES'}
                rows: send-sql db [{select ?} {\\' or 1=1 -- }]
                close db
                equal? rows [[{\\' or 1=1 -- }]]""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a file of this machine is not sent, though the query itself asks for it")
    void sendsNoFile() {
        assertThat(run(interpreter, openingWith("mysql", AMariadbInDocker.PASSWORD) + """
                send-sql db {create or replace table copied (line text)}
                failure: try [send-sql db {load data local infile '/etc/passwd' into table copied}]
                attempt [close db]
                error? failure""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("rows longer than one packet can hold are read whole")
    void readsLongRows() {
        assertThat(run(interpreter, openingWith("mysql", AMariadbInDocker.PASSWORD) + """
                length: 9000000
                send-sql db {set global max_allowed_packet=67108864}
                close db
                db: connect-sql ADDRESS
                rows: send-sql db reduce [ajoin ["select repeat('a'," length "), repeat('b'," length "), 'end'"]]
                close db
                reduce [length? rows/1/1 length? rows/1/2 rows/1/3]""".replace("ADDRESS",
                "mysql://root:" + AMariadbInDocker.PASSWORD + "@localhost:" + server.port() + "/shop")))
                .isEqualTo("""
                        [9000000 9000000 "end"]""");
    }

    @Test
    @DisplayName("the columns of a table are listed, the first one too")
    void listsColumns() {
        assertThat(run(interpreter, openingWith("mysql", AMariadbInDocker.PASSWORD) + """
                send-sql db {create or replace table listed (first_one int, second_one int)}
                found: send-sql db [field-list "listed"]
                close db
                collect [foreach column found/1/columns [keep column/name]]""")).isEqualTo("""
                ["first_one" "second_one"]""");
    }
}
