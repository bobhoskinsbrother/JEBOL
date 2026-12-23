package org.jebol.extension.postgres;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPostgres.class)
class SigningInApartFromTheAddressTest {

    private static final String USER = "till:n@/ann%40";
    private static final String PASSWORD = "p@ss:w/rd%40?&#+ é";

    private final PostgresServer server;
    private final AnInterpreterForPostgres script = AnInterpreterForPostgres.create();

    SigningInApartFromTheAddressTest(PostgresServer server) {
        this.server = server;
    }

    @BeforeEach
    void makeUser() {
        script.open(server.url());
        script.answerTo("""
                p/exec db {
                    DROP ROLE IF EXISTS "%1$s";
                    CREATE ROLE "%1$s" LOGIN PASSWORD '%2$s'
                }
                p/close db
                login: ["%1$s" "%2$s"]
                user: login/1
                secrets: make map! [db-password: "%2$s"]""".formatted(USER, PASSWORD));
    }

    private String address(String signIn, String rest) {
        return "postgres://" + signIn + "localhost:" + server.port() + rest;
    }

    private String whoOpens(String opening) {
        return script.answerTo("""
                db: %s
                also p/eval db "SELECT current_user" p/close db""".formatted(opening));
    }

    @Nested
    @DisplayName("postgres/open/with")
    class OpenWith {

        @Test
        @DisplayName("sends the user and the password as they are, with nothing to escape")
        void sendsThemAsTheyAre() {
            assertThat(whoOpens("p/open/with " + address("", "/postgres") + " login")).isEqualTo("""
                    ["%s"]""".formatted(USER));
        }

        @Test
        @DisplayName("uses them in place of the url's")
        void overridesUrls() {
            assertThat(whoOpens("p/open/with " + address("nobody:wrong@", "/postgres") + " login")).isEqualTo("""
                    ["%s"]""".formatted(USER));
        }

        @Test
        @DisplayName("looks up a word or a path in the block")
        void looksUpWords() {
            assertThat(whoOpens("p/open/with " + address("", "/postgres") + " [user secrets/db-password]"))
                    .isEqualTo("""
                            ["%s"]""".formatted(USER));
        }

        @Test
        @DisplayName("opens the database with the user's name when the url names none")
        void defaultsDatabaseToUser() {
            assertThat(script.failureOf("p/open/with " + address("nobody@", "") + " login"))
                    .contains("[POSTGRES] 3D000 database")
                    .contains(USER);
        }

        @Test
        @DisplayName("a wrong password is the server's own error, and shows no password")
        void reportsWrongPassword() {
            assertThat(script.failureOf("p/open/with " + address("", "/postgres") + " [user {wrong-secret}]"))
                    .contains("[POSTGRES] 28P01 password authentication failed for user")
                    .doesNotContain("wrong-secret");
        }

        @ParameterizedTest
        @ValueSource(strings = {"[]", "[{ann}]", "[{ann} {se-cret} {more}]", "[{ann} 12345]", "[12345 {se-cret}]",
                "[{} {se-cret}]", "[{ann} secrets/nothing]"})
        @DisplayName("anything but a user and a password is refused, and not shown")
        void refusesAnythingElse(String signIn) {
            assertThat(script.failureOf("p/open/with " + address("", "/postgres") + " " + signIn))
                    .contains("[POSTGRES] 08001 /with takes a block of two strings, a user and a password")
                    .doesNotContain("se-cret").doesNotContain("12345");
        }
    }

    @Nested
    @DisplayName("the scheme's own spec")
    class TheSpec {

        private String whoOpensPort(String spec) {
            return script.answerTo("""
                    port: open %s
                    also select write port "SELECT current_user" 'rows close port""".formatted(spec));
        }

        @Test
        @DisplayName("takes the user and the password as strings, sent as they are")
        void takesStrings() {
            assertThat(whoOpensPort("""
                    [scheme: 'postgres host: "localhost" port: %d path: %%/postgres user: login/1 pass: login/2]"""
                    .formatted(server.port()))).isEqualTo("""
                    ["%s"]""".formatted(USER));
        }

        @Test
        @DisplayName("takes them after a url's parts, in place of the url's")
        void overridesUrls() {
            assertThat(whoOpensPort("append decode-url " + address("nobody:wrong@", "/postgres")
                    + " [user: login/1 pass: login/2]")).isEqualTo("""
                    ["%s"]""".formatted(USER));
        }
    }
}
