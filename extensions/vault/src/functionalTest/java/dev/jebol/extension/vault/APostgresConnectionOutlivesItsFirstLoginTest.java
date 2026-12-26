package dev.jebol.extension.vault;

import dev.jebol.extension.postgres.PostgresServer;
import dev.jebol.extension.postgres.TheSuitesPostgres;
import dev.jebol.extension.vault.StandInVault.IssuedLogin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPostgres.class)
class APostgresConnectionOutlivesItsFirstLoginTest {

    private static final String KEEP_CONNECTED = """
            keep-connected: func [] [
                if vault/refresh-login session login [
                    postgres/close db
                    db: postgres/open/with shop reduce [login/user login/password]
                ]
                first postgres/eval db "SELECT current_user"
            ]""";

    private final PostgresServer postgres;
    private final AScriptWithVault script = new AScriptWithVault();
    private final AScriptWithVault administrator = new AScriptWithVault();
    private final String run = UUID.randomUUID().toString().substring(0, 8);

    APostgresConnectionOutlivesItsFirstLoginTest(PostgresServer postgres) {
        this.postgres = postgres;
    }

    @BeforeEach
    void issueRealLogins() {
        administrator.answerTo("""
                postgres: import 'postgres
                db: postgres/open %s""".formatted(postgres.url()));
        script.vault().letAppRoleTokensLast(Duration.ofDays(2), Duration.ofDays(30));
        script.vault().letLoginsLast(Duration.ofHours(1), Duration.ofHours(2));
        script.vault().issueLoginsWith(this::createUser, this::dropUser);
        script.answerTo("""
                postgres: import 'postgres
                shop: postgres://localhost:%d/postgres
                session: vault/open address role
                login: vault/issue-login session "shop-app"
                db: postgres/open/with shop reduce [login/user login/password]
                %s""".formatted(postgres.port(), KEEP_CONNECTED));
    }

    @AfterEach
    void stop() {
        script.answerTo("postgres/close db");
        script.vault().passTime(Duration.ofDays(3));
        administrator.answerTo("postgres/close db");
        script.close();
        administrator.close();
    }

    private IssuedLogin createUser(int number) {
        IssuedLogin login = new IssuedLogin("v-shop-" + run + "-" + number, "p@ss:w/rd%40?-" + number);
        assertThat(administrator.answerTo("""
                postgres/exec db {CREATE ROLE "%s" LOGIN PASSWORD '%s'}
                'created""".formatted(login.user(), login.password()))).isEqualTo("created");
        return login;
    }

    private void dropUser(IssuedLogin login) {
        assertThat(administrator.answerTo("""
                postgres/exec db {
                    SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE usename = '%1$s';
                    DROP ROLE "%1$s"
                }
                'dropped""".formatted(login.user()))).isEqualTo("dropped");
    }

    private String nameOf(int number) {
        return "v-shop-" + run + "-" + number;
    }

    @Test
    @DisplayName("a script that refreshes its login keeps its connection past the first lease, and a working one past the last")
    void holdsConnection() {
        assertThat(script.answerTo("keep-connected")).isEqualTo(nameOf(1));

        script.passTime(Duration.ofMinutes(45));
        assertThat(script.answerTo("keep-connected")).isEqualTo(nameOf(1));

        script.passTime(Duration.ofMinutes(30));
        assertThat(script.answerTo("keep-connected")).as("past the end of the first lease").isEqualTo(nameOf(1));

        script.passTime(Duration.ofMinutes(20));
        assertThat(script.answerTo("keep-connected")).isEqualTo(nameOf(1));

        script.passTime(Duration.ofMinutes(18));
        assertThat(script.answerTo("keep-connected")).as("near its longest life").isEqualTo(nameOf(2));

        script.passTime(Duration.ofMinutes(20));
        assertThat(script.answerTo("keep-connected")).as("after the first user is gone").isEqualTo(nameOf(2));
    }

    @Test
    @DisplayName("a script that does not is cut off when the lease ends")
    void losesConnectionWithoutRefreshing() {
        script.passTime(Duration.ofMinutes(61));
        assertThat(script.failureOf("postgres/eval db {SELECT 1}")).isNotEqualTo("no error");
    }
}
