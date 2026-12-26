package dev.jebol.optional.mysql;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.tcp.ACannedPeer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheMysqlClientWithstandsAHostileServerTest {

    private static final int PROTOCOL_41 = 512;
    private static final int LOCAL_FILES = 128;
    private static final int SECURE_CONNECTION = 32_768;
    private static final int MULTI_QUERIES = 65_536;
    private static final int EVERYTHING_BUT_TLS = 0xFFFFF7FF;
    private static final int IN_A_TRANSACTION_AND_NOTHING_ELSE = 1;
    private static final int NO_BACKSLASH_ESCAPES = 512;
    private static final String OK = "\0\0\0\2\0\0\0";
    private static final String END = "\u00FE\0\0\2\0";
    private static final int HEADER = 4;
    private static final int CAPABILITIES_AND_LIMITS = 32;

    private final ACannedPeer peer = new ACannedPeer();
    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withNetwork(peer),
            OutputPort.discard(),
            Bounds.standard()
                    .withTimeLimit(Duration.ofSeconds(60))
                    .grant(HostService.NETWORK)
                    .grant(HostService.CLOCK));

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String little(long number, int bytes) {
        StringBuilder written = new StringBuilder();
        for (int at = 0; at < bytes; at++) {
            written.append((char) (number >> 8 * at & 0xFF));
        }
        return written.toString();
    }

    private static String packet(int sequence, String body) {
        return little(body.length(), 3) + (char) sequence + body;
    }

    private static String greeting(int capabilities, int status) {
        return packet(0, "\n8.0.0\0" + little(1, 4) + "12345678\0" + little(capabilities, 2) + "\u001C"
                + little(status, 2) + little(capabilities >>> 16, 2) + "\u0015" + "\0".repeat(10) + "123456789012\0");
    }

    private static String field(String text) {
        return (char) text.length() + text;
    }

    private static String column(String name) {
        return field("def") + field("db") + field("t") + field("t") + field(name) + field(name)
                + "\u000C" + little(33, 2) + little(10, 4) + "\u00FD" + little(0, 2) + "\0" + "\0\0";
    }

    private static String answer(String... bodies) {
        StringBuilder all = new StringBuilder();
        for (int at = 0; at < bodies.length; at++) {
            all.append(packet(at + 1, bodies[at]));
        }
        return all.toString();
    }

    private String connect() {
        return run("""
                import 'mysql
                system/options/log/mysql: 0
                db: make port! mysql://me:secret@db.example/shop
                db/spec/timeout: 5
                outcome: try [connect-sql db {connected}]
                either error? outcome [form reduce [outcome/id outcome/arg1 outcome/arg2]] [outcome]""");
    }

    private void signIn(int status) {
        peer.willReply(greeting(EVERYTHING_BUT_TLS, status)).willReply(packet(2, OK));
        assertThat(connect()).isEqualTo("\"connected\"");
    }

    private void signIn() {
        signIn(2);
    }

    private String query(String query) {
        return run(String.format("""
                outcome: try [send-sql db %s]
                either error? outcome [form reduce [outcome/id outcome/arg1]] [outcome]""", query));
    }

    private String lastSent() {
        List<String> sent = peer.whatItWasSent();
        return sent.get(sent.size() - 1);
    }

    private String everythingSent() {
        return String.join("", peer.whatItWasSent());
    }

    private static long number(String bytes) {
        long total = 0;
        for (int at = bytes.length() - 1; at >= 0; at--) {
            total = total << 8 | bytes.charAt(at);
        }
        return total;
    }

    @Nested
    @DisplayName("signing in")
    class SigningIn {

        @Test
        @DisplayName("names the database in the address, and opens one connection")
        void namesDatabase() {
            signIn();

            assertThat(lastSent()).endsWith("shop\0");
            assertThat(peer.addressesReached()).hasSize(1);
        }

        @Test
        @DisplayName("offers no file of this machine and not several statements in one query, and says its text is UTF-8")
        void offersOnlyWhatItMeans() {
            signIn();

            long offered = number(lastSent().substring(HEADER, HEADER + 4));
            assertThat(offered & LOCAL_FILES).isZero();
            assertThat(offered & MULTI_QUERIES).isZero();
            assertThat((int) lastSent().charAt(HEADER + 8)).isEqualTo(45);
        }

        @Test
        @DisplayName("offers several statements when the port's spec asks for them")
        void offersSeveralStatements() {
            peer.willReply(greeting(EVERYTHING_BUT_TLS, 2)).willReply(packet(2, OK));
            run("""
                    import 'mysql
                    system/options/log/mysql: 0
                    db: make port! mysql://me:secret@db.example/shop
                    db/spec/multi-queries: true
                    connect-sql db""");

            assertThat(number(lastSent().substring(HEADER, HEADER + 4)) & MULTI_QUERIES).isNotZero();
        }

        @ParameterizedTest
        @ValueSource(strings = {"caching_sha2_password", "mysql_clear_password"})
        @DisplayName("is refused when the server asks for a sign-in this client has not, and nothing more is sent")
        void refusesOtherSignIn(String plugin) {
            peer.willReply(greeting(EVERYTHING_BUT_TLS, 2)).willReply(packet(2, "\u00FE" + plugin + "\0" + "x".repeat(20) + "\0"));

            assertThat(connect()).contains("a sign-in this client does not have").contains(plugin);
            assertThat(peer.whatItWasSent()).hasSize(1);
        }

        @Test
        @DisplayName("does not go back to the sign-in from before MySQL 4.1")
        void refusesOldPassword() {
            peer.willReply(greeting(EVERYTHING_BUT_TLS, 2)).willReply(packet(2, "\u00FE"));

            assertThat(connect()).contains("before MySQL 4.1");
            assertThat(peer.whatItWasSent()).hasSize(1);
        }

        @Test
        @DisplayName("is refused by a reply that is neither a yes nor a no")
        void refusesUnknownReply() {
            peer.willReply(greeting(EVERYTHING_BUT_TLS, 2)).willReply(packet(2, "\1\3"));

            assertThat(connect()).contains("did not answer the sign-in");
        }

        @ParameterizedTest
        @ValueSource(ints = {EVERYTHING_BUT_TLS & ~PROTOCOL_41, EVERYTHING_BUT_TLS & ~SECURE_CONNECTION, 0})
        @DisplayName("sends nothing to a server that says it is from before MySQL 4.1")
        void refusesOldServer(int capabilities) {
            peer.willReply(greeting(capabilities, 2));

            assertThat(connect()).contains("before MySQL 4.1");
            assertThat(peer.whatItWasSent()).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"\n", "\n8.0.0\0", "HTTP/1.1 400 Bad Request\r\n\r\n"})
        @DisplayName("sends nothing to what is no MySQL server")
        void refusesOtherServer(String body) {
            peer.willReply(packet(0, body));

            assertThat(connect()).contains("no MySQL server");
            assertThat(peer.whatItWasSent()).isEmpty();
        }

        @Test
        @DisplayName("over mysqls sends nothing to a server that offers no encryption")
        void refusesPlainServerOverMysqls() {
            peer.willReply(greeting(EVERYTHING_BUT_TLS, 2));

            assertThat(run("""
                    import 'mysql
                    system/options/log/mysql: 0
                    outcome: try [connect-sql mysqls://me:secret@db.example/shop]
                    outcome/arg1""")).contains("offers no encryption");
            assertThat(peer.whatItWasSent()).isEmpty();
        }

        @Test
        @DisplayName("refuses a name with a zero byte, which would end it early")
        void refusesZeroByte() {
            assertThat(run("""
                    import 'mysql
                    db: make port! mysql://db.example/shop
                    db/spec/user: {me^@admin}
                    outcome: try [open db]
                    outcome/arg1""")).contains("zero byte");
            assertThat(peer.addressesReached()).isEmpty();
        }

        @Test
        @DisplayName("reports the server's own error for a wrong password, and the port can be opened again")
        void reportsWrongPassword() {
            peer.willReply(greeting(EVERYTHING_BUT_TLS, 2))
                    .willReply(packet(2, "\u00FF" + little(1045, 2) + "#28000Access denied"));

            assertThat(connect()).contains("1045").contains("Access denied");
            assertThat(run("open? db")).isNotEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("what a script sends")
    class Sending {

        private String queryText() {
            return lastSent().substring(HEADER + 1);
        }

        private String textFor(String query) {
            signIn();
            peer.willReply(answer(OK));
            query(query);
            return queryText();
        }

        @Test
        @DisplayName("a query that begins with a bracket is sent as it is, and not run")
        void runsNoQueryAsCode() {
            assertThat(run("ran?: false")).isEqualTo("#(false)");
            assertThat(textFor("{[{select ?} (ran?: true 1)]}")).isEqualTo("[{select ?} (ran?: true 1)]");
            assertThat(run("ran?")).isEqualTo("#(false)");
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
                "to char! 39 | '\\''",
                "first [a'b] | 'a\\'b'",
                "to issue! {a'b} | 'a\\'b'",
                "to tag! {a'b} | '<a\\'b>'",
                "'name | name",
                "7 | 7",
                "true | true",
                "50% | '50%'",
                "#{00FF27} | _binary 0x00FF27",
        })
        @DisplayName("no value can end the string it is written in")
        void quotesEveryValue(String value, String sql) {
            assertThat(textFor("[{select ?} " + value + "]")).isEqualTo("select " + sql);
        }

        @Test
        @DisplayName("a quote is doubled for a server that takes a backslash as it is")
        void doublesQuotes() {
            signIn(NO_BACKSLASH_ESCAPES);
            peer.willReply(answer(OK));
            query("[{select ?} {it's \\}]");

            assertThat(queryText()).isEqualTo("select 'it''s \\'");
        }

        @Test
        @DisplayName("and with a backslash again once the server says it reads one")
        void followsServersStatus() {
            signIn(NO_BACKSLASH_ESCAPES);
            peer.willReply(answer("\0\0\0" + little(IN_A_TRANSACTION_AND_NOTHING_ELSE, 2) + "\0\0")).willReply(answer(OK));
            query("{set sql_mode=''}");
            query("[{select ?} {it's}]");

            assertThat(queryText()).isEqualTo("select 'it\\'s'");
        }
    }

    @Nested
    @DisplayName("what the server answers")
    class Answering {

        private String answering(String... bodies) {
            signIn();
            peer.willReply(answer(bodies));
            return query("{select 1}");
        }

        @Test
        @DisplayName("rows are read whole")
        void readsRows() {
            assertThat(answering("\2", column("a"), column("b"), END, field("x") + field("y"), "\u00FB" + field("z"), END))
                    .isEqualTo("""
                            [["x" "y"] [_ "z"]]""");
        }

        @ParameterizedTest
        @ValueSource(strings = {"/etc/passwd", "in-folder.txt"})
        @DisplayName("a request for a file of this machine is refused, and nothing is sent")
        void sendsNoFile(String path) {
            assertThat(answering("\u00FB" + path)).contains("asked for a file");
            assertThat(peer.whatItWasSent()).hasSize(2);
            assertThat(run("open? db")).isNotEqualTo("#(true)");
        }

        @Test
        @DisplayName("a field longer than its own row is refused, not read out of the next one")
        void readsNoFieldIntoNextRow() {
            assertThat(answering("\1", column("a"), END, "\u0030x", field("secret of the next row, which is long enough"), END))
                    .contains("does not hold its own fields");
        }

        @ParameterizedTest
        @ValueSource(strings = {"\u00FC\u00FF\u00FFx", "\u00FD\u00FF\u00FF\u00FFx", "\u00FE\u00FF\u00FF\u00FF\u00FF\u00FF\u00FF\u00FF\u00FFx",
                "\u00FE\u00FF\u00FF\u00FF\u00FF\u00FF\u00FF\u00FF\u007Fx", "\u00FC", "\u00FD\1", "", "\1x\1y"})
        @DisplayName("and so is one whose length is wrong in any form, and a row with too many")
        void refusesWrongLengths(String row) {
            assertThat(answering("\1", column("a"), END, row, END)).containsAnyOf("own fields", "empty packet");
        }

        @Test
        @DisplayName("a number of columns that no table can have is refused before room is made for them")
        void refusesTooManyColumns() {
            assertThat(answering("\u00FE\u00FF\u00FF\u00FF\u00FF\u00FF\0\0\0")).contains("number of columns");
        }

        @ParameterizedTest
        @CsvSource({"1, more columns", "3, fewer columns"})
        @DisplayName("more columns or fewer than it said are refused")
        void refusesWrongColumnCount(int said, String reason) {
            assertThat(answering(String.valueOf((char) said), column("a"), column("b"), END, field("x"), END)).contains(reason);
        }

        @Test
        @DisplayName("an answer longer than max-content is refused, however many packets it comes in")
        void stopsAtMaxContent() {
            signIn();
            run("db/spec/max-content: 1000");
            String[] rows = new String[40];
            Arrays.fill(rows, field("x".repeat(60)));
            rows[0] = "\1";
            rows[1] = column("a");
            rows[2] = END;
            peer.willReply(answer(rows));

            assertThat(query("{select 1}")).contains("max-content");
        }

        @Test
        @DisplayName("an answer that ends in the middle is an error once the server closes")
        void refusesCutAnswer() {
            signIn();
            peer.willReply(answer("\1", column("a")) + "\u0010\0").closingOnceAllIsSaid();

            assertThat(query("{select 1}")).contains("not-connected");
        }

        @Test
        @DisplayName("an error leaves the connection for the next query, whose answer is its own")
        void goesOnAfterError() {
            signIn();
            peer.willReply(answer("\u00FF" + little(1054, 2) + "#42S22Unknown column"))
                    .willReply(answer("\1", column("a"), END, field("x"), END));

            assertThat(query("{select nonsense}")).contains("1054");
            assertThat(query("{select a}")).isEqualTo("""
                    [["x"]]""");
        }

        @Test
        @DisplayName("what it sends before it is asked is not taken for the next answer")
        void dropsWhatWasNotAskedFor() {
            signIn();
            String row = "\1";
            peer.willReply(answer(OK) + answer(row, column("a"), END, field("planted"), END))
                    .willReply(answer(row, column("a"), END, field("real"), END));
            query("{update t set a=1}");

            assertThat(query("{select a}")).isEqualTo("""
                    [["real"]]""");
        }
    }

    @Test
    @DisplayName("a password is not kept once the server has taken it, nor shown in what is sent")
    void forgetsPassword() {
        signIn();

        assertThat(run("db/spec/pass")).isEqualTo("_");
        assertThat(run("not none? find mold db {secret}")).isEqualTo("#(false)");
        assertThat(everythingSent()).doesNotContain("secret");
    }
}
