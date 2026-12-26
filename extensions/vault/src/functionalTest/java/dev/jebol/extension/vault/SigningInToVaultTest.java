package dev.jebol.extension.vault;

import dev.jebol.extension.vault.StandInVault.Asked;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class SigningInToVaultTest {

    private static final Duration AN_HOUR = Duration.ofHours(1);
    private static final Duration A_DAY = Duration.ofDays(1);

    private final AScriptWithVault script = new AScriptWithVault();
    private final StandInVault vault = script.vault();

    @AfterEach
    void stopVault() {
        script.close();
    }

    @Nested
    @DisplayName("the module")
    class TheModule {

        @Test
        @DisplayName("exports nothing, so the natives of the same names stay")
        void exportsNothing() {
            assertThat(script.answerTo("""
                    before: :open
                    s: spec-of import 'vault
                    reduce [s/name s/type s/version s/exports same? :before :open]"""))
                    .isEqualTo("[vault module 1.0.0 [] #(true)]");
        }
    }

    @Nested
    @DisplayName("with a token")
    class WithToken {

        @Test
        @DisplayName("asks how long the token lasts, sending it in its header alone")
        void looksTokenUp() {
            String token = vault.makeToken(AN_HOUR, A_DAY, true);
            assertThat(script.answerTo("""
                    session: vault/open address "%s"
                    session/address""".formatted(token))).isEqualTo(vault.address());
            assertThat(vault.askedFor()).containsExactly("GET /v1/auth/token/lookup-self");
            Asked asked = vault.asked().getFirst();
            assertThat(asked.headers()).containsEntry("x-vault-token", token).containsEntry("x-vault-request", "true");
        }

        @Test
        @DisplayName("leaves out the space and line end a file ends with")
        void trimsToken() {
            String token = vault.makeToken(AN_HOUR, A_DAY, true);
            script.answerTo("vault/open address {  " + token + "^/}");
            assertThat(vault.asked().getFirst().headers()).containsEntry("x-vault-token", token);
        }

        @Test
        @DisplayName("a token that is no good is refused at once, in the server's words and without the token")
        void refusesWrongToken() {
            assertThat(script.failureOf("vault/open address {hvs.wrong}"))
                    .isEqualTo("access protocol [VAULT] 403 permission denied: auth/token/lookup-self");
        }

        @Test
        @DisplayName("is renewed when two thirds of its time have gone, by the next request")
        void renewsToken() {
            vault.keepSecret("secret/shop", """
                    {"a":1}""");
            script.openWithToken(AN_HOUR, A_DAY, true);
            script.passTime(Duration.ofMinutes(39));
            script.answerTo("vault/read session {shop}");
            assertThat(vault.askedFor()).containsExactly("GET /v1/secret/data/shop");
            vault.forgetWhatWasAsked();
            script.passTime(Duration.ofMinutes(2));
            script.answerTo("vault/read session {shop}");
            assertThat(vault.askedFor())
                    .containsExactly("POST /v1/auth/token/renew-self", "GET /v1/secret/data/shop");
            script.passTime(Duration.ofMinutes(39));
            assertThat(script.answerTo("mold/flat vault/read session {shop}")).isEqualTo("#[a: 1]");
        }

        @Test
        @DisplayName("that cannot be renewed is used until it ends, with no request to renew it")
        void usesTokenUntilItEnds() {
            vault.keepSecret("secret/shop", """
                    {"a":1}""");
            script.openWithToken(AN_HOUR, A_DAY, false);
            script.passTime(Duration.ofMinutes(50));
            assertThat(script.answerTo("mold/flat vault/read session {shop}")).isEqualTo("#[a: 1]");
            assertThat(vault.askedFor()).containsExactly("GET /v1/secret/data/shop");
            script.passTime(Duration.ofMinutes(11));
            assertThat(script.failureOf("vault/read session {shop}")).contains("[VAULT] 403 permission denied");
        }

        @Test
        @DisplayName("that has met its longest life is not renewed again and again")
        void stopsRenewingAtLongestLife() {
            vault.keepSecret("secret/shop", """
                    {"a":1}""");
            script.openWithToken(AN_HOUR, AN_HOUR, true);
            script.passTime(Duration.ofMinutes(50));
            script.answerTo("vault/read session {shop} vault/read session {shop}");
            assertThat(vault.askedFor()).containsExactly("POST /v1/auth/token/renew-self",
                    "GET /v1/secret/data/shop", "GET /v1/secret/data/shop");
        }

        @ParameterizedTest
        @ValueSource(ints = {429, 500, 503})
        @DisplayName("that a server in trouble did not renew is used as it is, and renewed by a later request")
        void renewsLaterWhenServerIsInTrouble(int status) {
            vault.keepSecret("secret/shop", """
                    {"a":1}""");
            script.openWithToken(AN_HOUR, A_DAY, true);
            script.passTime(Duration.ofMinutes(45));
            vault.replyTo("auth/token/renew-self", status, """
                    {"errors":["try later"]}""");
            assertThat(script.answerTo("mold/flat vault/read session {shop}")).isEqualTo("#[a: 1]");
            vault.replyAsUsualTo("auth/token/renew-self");
            script.answerTo("vault/read session {shop}");
            script.passTime(Duration.ofMinutes(39));
            assertThat(script.answerTo("mold/flat vault/read session {shop}")).isEqualTo("#[a: 1]");
            assertThat(vault.askedFor()).containsExactly(
                    "POST /v1/auth/token/renew-self", "GET /v1/secret/data/shop",
                    "POST /v1/auth/token/renew-self", "GET /v1/secret/data/shop",
                    "GET /v1/secret/data/shop");
        }

        @Test
        @DisplayName("that never ends is never renewed")
        void leavesRootTokenAlone() {
            vault.keepSecret("secret/shop", """
                    {"a":1}""");
            script.openWithToken(Duration.ZERO, Duration.ZERO, false);
            script.passTime(Duration.ofDays(400));
            script.answerTo("vault/read session {shop}");
            assertThat(vault.askedFor()).containsExactly("GET /v1/secret/data/shop");
        }
    }

    @Nested
    @DisplayName("with an AppRole")
    class WithAppRole {

        @Test
        @DisplayName("sends the role id and the secret id, looked up when they are words, and uses the token it is given")
        void signsIn() {
            vault.keepSecret("secret/shop", """
                    {"a":1}""");
            assertThat(script.answerTo("""
                    ids: object [role-id: role/1]
                    secret-id: role/2
                    session: vault/open address [ids/role-id secret-id]
                    mold/flat vault/read session {shop}""")).isEqualTo("#[a: 1]");
            assertThat(vault.askedFor()).containsExactly("POST /v1/auth/approle/login", "GET /v1/secret/data/shop");
            assertThat(vault.asked().getFirst().headers()).doesNotContainKey("x-vault-token");
        }

        @Test
        @DisplayName("/mount names the engine it is mounted at")
        void usesMount() {
            vault.mountAppRoleAt("team/robots");
            script.answerTo("vault/open/mount address role {team/robots}");
            assertThat(vault.askedFor()).containsExactly("POST /v1/auth/team/robots/login");
        }

        @Test
        @DisplayName("a wrong secret id is refused in the server's words, and not shown")
        void refusesWrongSecret() {
            assertThat(script.failureOf("vault/open address reduce [role/1 {se-cret}]"))
                    .isEqualTo("access protocol [VAULT] 400 invalid role or secret ID: auth/approle/login");
        }

        @Test
        @DisplayName("signs in again when its token has met its longest life")
        void signsInAgain() {
            vault.keepSecret("secret/shop", """
                    {"a":1}""");
            vault.letAppRoleTokensLast(Duration.ofMinutes(20), Duration.ofMinutes(20));
            script.openWithAppRole();
            script.passTime(Duration.ofMinutes(15));
            assertThat(script.answerTo("mold/flat vault/read session {shop}")).isEqualTo("#[a: 1]");
            assertThat(vault.askedFor()).containsExactly("POST /v1/auth/token/renew-self",
                    "POST /v1/auth/approle/login", "GET /v1/secret/data/shop");
            script.passTime(Duration.ofMinutes(12));
            assertThat(script.answerTo("mold/flat vault/read session {shop}")).isEqualTo("#[a: 1]");
        }

        @Test
        @DisplayName("does not sign in again for a server in trouble, whose token is still good")
        void keepsTokenWhenServerIsInTrouble() {
            vault.keepSecret("secret/shop", """
                    {"a":1}""");
            script.openWithAppRole();
            script.passTime(Duration.ofMinutes(15));
            vault.replyTo("auth/token/renew-self", 503, "");
            assertThat(script.answerTo("mold/flat vault/read session {shop}")).isEqualTo("#[a: 1]");
            assertThat(vault.askedFor())
                    .containsExactly("POST /v1/auth/token/renew-self", "GET /v1/secret/data/shop");
        }

        @Test
        @DisplayName("signs in again when its token ended while nothing was asked")
        void signsInAgainAfterTokenEnded() {
            vault.keepSecret("secret/shop", """
                    {"a":1}""");
            script.openWithAppRole();
            script.passTime(Duration.ofHours(9));
            assertThat(script.answerTo("mold/flat vault/read session {shop}")).isEqualTo("#[a: 1]");
        }
    }

    @Nested
    @DisplayName("whichever way")
    class WhicheverWay {

        @ParameterizedTest
        @ValueSource(strings = {"[]", "[{one}]", "[{one} 2]", "[{one} {two} {se-cret}]", "[{} {se-cret}]", "{}", "{ ^/}"})
        @DisplayName("anything but a token or two ids is refused before anything is sent, and not shown")
        void refusesAnythingElse(String login) {
            assertThat(script.failureOf("vault/open address " + login)).isEqualTo("access protocol "
                    + "[VAULT] sign in with a token, or a block of a role id and a secret id");
            assertThat(vault.asked()).isEmpty();
        }

        @Test
        @DisplayName("the session shows its address and no token, role id or secret id")
        void hidesSecrets() {
            String token = vault.makeToken(AN_HOUR, A_DAY, true);
            assertThat(script.answerTo("mold vault/open address role")).contains(vault.address())
                    .doesNotContain(StandInVault.ROLE_ID).doesNotContain(StandInVault.SECRET_ID).doesNotContain("hvs.");
            assertThat(script.answerTo("mold vault/open address {" + token + "}")).doesNotContain(token);
        }

        @Test
        @DisplayName("/namespace is sent with every request")
        void sendsNamespace() {
            vault.keepSecret("secret/shop", """
                    {"a":1}""");
            script.answerTo("""
                    session: vault/open/namespace address role "teams/shop"
                    vault/read session {shop}""");
            assertThat(vault.asked()).hasSize(2).allSatisfy(asked ->
                    assertThat(asked.headers()).containsEntry("x-vault-namespace", "teams/shop"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"http://vault.example.com:8200", "http://127.0.0.1.example.com", "http://localhost.example.com",
                "ftp://127.0.0.1"})
        @DisplayName("an address without TLS on another machine is refused before anything is sent")
        void refusesClearText(String address) {
            assertThat(script.failureOf("vault/open " + address + " role")).isEqualTo("access protocol "
                    + "[VAULT] http sends secrets in the clear; use https, or open/clear-text");
        }

        @Test
        @DisplayName("/clear-text allows http to another machine, which is then asked")
        void allowsClearText() {
            String tooLongToBeAskedFor = "a".repeat(64);

            assertThat(script.failureOf("vault/open/clear-text http://" + tooLongToBeAskedFor + ":8200 role"))
                    .isNotEqualTo("no error").doesNotContain("in the clear");
        }

        @Test
        @DisplayName("an address that ends in a slash is the same server")
        void takesTrailingSlash() {
            script.answerTo("vault/open to url! join address {/} role");
            assertThat(vault.askedFor()).containsExactly("POST /v1/auth/approle/login");
        }

        @Test
        @DisplayName("SECURE is asked about the server, and a refusal sends nothing")
        void asksSecure() {
            assertThat(script.failureOf("""
                    secure [net quit]
                    secure [net throw]
                    vault/open address role""")).startsWith("Access security tcp://");
            assertThat(vault.asked()).isEmpty();
        }
    }

    @Nested
    @DisplayName("a reply that is no answer")
    class NoAnswer {

        @Test
        @DisplayName("from a server that is sealed is its status and its words")
        void reportsSealedServer() {
            vault.replyTo("auth/approle/login", 503, """
                    {"errors":["Vault is sealed","try later"]}""");
            assertThat(script.failureOf("vault/open address role"))
                    .isEqualTo("access protocol [VAULT] 503 Vault is sealed, try later: auth/approle/login");
        }

        @ParameterizedTest
        @ValueSource(strings = {"<html>Bad gateway</html>", "", "[1,2]", """
                {"errors":7}"""})
        @DisplayName("from something in front of the server is its status")
        void reportsWhatIsNotJson(String body) {
            vault.replyTo("auth/approle/login", 502, body);
            assertThat(script.failureOf("vault/open address role"))
                    .isEqualTo("access protocol [VAULT] 502 Bad Gateway: auth/approle/login");
        }

        @ParameterizedTest
        @ValueSource(strings = {"<html>Sign in to the guest network</html>", "", "[1,2]", """
                {"auth":null}""", """
                {"auth":{}}"""})
        @DisplayName("though its status is 200 says what came is not Vault's")
        void reportsAnotherServersPage(String body) {
            vault.replyTo("auth/approle/login", 200, body);
            assertThat(script.failureOf("vault/open address role"))
                    .isEqualTo("access protocol [VAULT] 200 not a reply of Vault's: auth/approle/login");
        }

        @Test
        @DisplayName("but a redirect names where it points, and nothing is sent there")
        void doesNotFollowRedirect() {
            try (StandInVault other = new StandInVault()) {
                vault.redirectTo("auth/approle/login", other.address() + "/v1/auth/approle/login");
                assertThat(script.failureOf("vault/open address role")).isEqualTo(
                        "access protocol [VAULT] 307 sent on to " + other.address()
                                + "/v1/auth/approle/login: auth/approle/login");
                assertThat(other.asked()).isEmpty();
            }
        }
    }
}
