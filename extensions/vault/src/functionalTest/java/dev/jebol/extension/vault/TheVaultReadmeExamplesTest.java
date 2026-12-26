package dev.jebol.extension.vault;

import dev.jebol.extension.postgres.PostgresServer;
import dev.jebol.extension.postgres.TheSuitesPostgres;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "it reads extensions/vault/README.md, which only the repository has")
@ExtendWith(TheSuitesPostgres.class)
class TheVaultReadmeExamplesTest {

    private static final Pattern REBOL_BLOCK = Pattern.compile("```rebol\n(.*?)```", Pattern.DOTALL);

    private static final Pattern CODE_AND_ANSWER = Pattern.compile("(.*?)(?:;== ([^\n]*)\n|\\z)", Pattern.DOTALL);

    private final PostgresServer postgres;

    TheVaultReadmeExamplesTest(PostgresServer postgres) {
        this.postgres = postgres;
    }

    @Test
    @DisplayName("every example in the README returns what the README says, run in order as one script")
    void returnsWhatReadmeSays(@TempDir Path folder) throws IOException {
        try (AScriptWithVault script = new AScriptWithVault(folder)) {
            StandInVault vault = script.vault();
            vault.keepSecret("secret/shop/mail", """
                    {"password":"p@ss:w/rd"}""");
            vault.issueLoginsWith(number -> new StandInVault.IssuedLogin(PostgresServer.USER, PostgresServer.PASSWORD),
                    login -> {
                    });
            Files.writeString(folder.resolve("vault-token"),
                    vault.makeToken(Duration.ofHours(1), Duration.ofDays(1), true) + "\n");
            script.answerTo("role-id: role/1 secret-id: role/2");

            int checked = 0;
            Matcher blocks = REBOL_BLOCK.matcher(Files.readString(Path.of("README.md")).replace("\r\n", "\n"));
            while (blocks.find()) {
                Matcher examples = CODE_AND_ANSWER.matcher(blocks.group(1));
                while (examples.find() && !examples.group(1).isBlank()) {
                    String code = examples.group(1).replace("https://vault.example.com:8200", vault.address())
                            .replace("localhost/", "localhost:" + postgres.port() + "/");
                    String answer = script.answerTo("""
                            set/any 'answer do [%s]
                            either unset? :answer ['unset] [mold :answer]""".formatted(code));
                    assertThat(answer).as(code).doesNotStartWith("** ");
                    if (examples.group(2) != null) {
                        assertThat(answer).as(code).isEqualTo(examples.group(2));
                        checked++;
                    }
                }
            }
            assertThat(checked).isEqualTo(3);
            assertThat(script.answerTo("postgres/close db 'closed")).isEqualTo("closed");
        }
    }
}
