package org.jebol.extension.vault;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class ReadingSecretsAndLoginsTest {

    private final AScriptWithVault script = new AScriptWithVault();
    private final StandInVault vault = script.vault();

    @BeforeEach
    void signIn() {
        vault.letAppRoleTokensLast(Duration.ofDays(2), Duration.ofDays(30));
        script.openWithAppRole();
    }

    @AfterEach
    void stopVault() {
        script.close();
    }

    @Nested
    @DisplayName("vault/read")
    class Read {

        @Test
        @DisplayName("returns the secret's own keys and values in a map")
        void returnsData() {
            vault.keepSecret("secret/shop/db", """
                    {"user":"ann","password":"p@ss:w/rd é","port":5432,"old key":null}""");
            assertThat(script.answerTo("""
                    secret: vault/read session "shop/db"
                    reduce [map? secret secret/user secret/password secret/port select secret "old key"]"""))
                    .isEqualTo("""
                            [#(true) "ann" "p@ss:w/rd é" 5432 _]""");
        }

        @Test
        @DisplayName("returns the newest version, and /version an older one")
        void returnsVersions() {
            vault.keepSecret("secret/shop", """
                    {"v":"old"}""", """
                    {"v":"new"}""");
            assertThat(script.answerTo("""
                    newest: vault/read session "shop"
                    first-one: vault/read/version session "shop" 1
                    reduce [newest/v first-one/v]""")).isEqualTo("""
                    ["new" "old"]""");
            assertThat(vault.askedFor()).containsExactly(
                    "GET /v1/secret/data/shop", "GET /v1/secret/data/shop?version=1");
        }

        @Test
        @DisplayName("/mount names another store")
        void usesMount() {
            vault.keepSecret("kv/shop", """
                    {"a":1}""");
            assertThat(script.answerTo("mold/flat vault/read/mount session {shop} {kv}")).isEqualTo("#[a: 1]");
        }

        @Test
        @DisplayName("a path with nothing in it says so")
        void reportsMissingSecret() {
            assertThat(script.failureOf("vault/read session {nothing}"))
                    .isEqualTo("access protocol [VAULT] 404 nothing there: secret/data/nothing");
        }

        @Test
        @DisplayName("and so does a secret whose newest version was deleted")
        void reportsDeletedSecret() {
            vault.keepSecret("secret/shop", """
                    {"a":1}""", "null");
            assertThat(script.failureOf("vault/read session {shop}"))
                    .isEqualTo("access protocol [VAULT] 404 nothing there: secret/data/shop");
        }

        @Test
        @DisplayName("escapes what a path holds, so none of it is read as a question or another path")
        void escapesPath() {
            script.failureOf("vault/read session {shop é/a?version=1#x%2F}");
            assertThat(vault.askedFor()).containsExactly(
                    "GET /v1/secret/data/shop%20%C3%A9/a%3Fversion%3D1%23x%252F");
        }

        @ParameterizedTest
        @ValueSource(strings = {"../sys/policies", "shop/../../sys", "shop/..", ".", "shop//db", "/shop", "shop/", ""})
        @DisplayName("a path that climbs, or has an empty part, is refused before anything is sent")
        void refusesClimbingPath(String path) {
            assertThat(script.failureOf("vault/read session {" + path + "}"))
                    .startsWith("access protocol [VAULT] not a path: ");
            assertThat(script.failureOf("vault/read/mount session {shop} {" + path + "}"))
                    .startsWith("access protocol [VAULT] not a path: ");
            assertThat(vault.asked()).isEmpty();
        }
    }

    @Nested
    @DisplayName("vault/issue-login")
    class IssueLogin {

        @Test
        @DisplayName("returns a user, a password and when they end")
        void returnsLogin() {
            assertThat(script.answerTo("""
                    login: vault/issue-login session "shop-app"
                    left: difference login/ends now/precise
                    reduce [login/user login/password left > 0:59:30 left <= 1:00]""")).isEqualTo("""
                    ["v-shop-1" "p@ss:w/rd%40-1" #(true) #(true)]""");
            assertThat(vault.askedFor()).containsExactly("GET /v1/database/creds/shop-app");
        }

        @Test
        @DisplayName("/mount names another database engine")
        void usesMount() {
            script.answerTo("vault/issue-login/mount session {shop-app} {shop-database}");
            assertThat(vault.askedFor()).containsExactly("GET /v1/shop-database/creds/shop-app");
        }

        @Test
        @DisplayName("a role the server does not know is refused in its words")
        void refusesUnknownRole() {
            assertThat(script.failureOf("vault/issue-login session {nobody}"))
                    .isEqualTo("access protocol [VAULT] 400 unknown role: nobody: database/creds/nobody");
        }
    }

    @Nested
    @DisplayName("vault/refresh-login")
    class RefreshLogin {

        @BeforeEach
        void issueLogin() {
            script.answerTo("login: vault/issue-login session {shop-app}");
            vault.forgetWhatWasAsked();
        }

        private String refresh() {
            return script.answerTo("reduce [vault/refresh-login session login login/user]");
        }

        @Test
        @DisplayName("asks nothing while a third of the lease is still to come")
        void leavesGoodLoginAlone() {
            script.passTime(Duration.ofMinutes(39));
            assertThat(refresh()).isEqualTo("""
                    [#(false) "v-shop-1"]""");
            assertThat(vault.asked()).isEmpty();
        }

        @Test
        @DisplayName("renews the lease after that, and the login is the same one for longer")
        void renewsLease() {
            script.passTime(Duration.ofMinutes(41));
            assertThat(refresh()).isEqualTo("""
                    [#(false) "v-shop-1"]""");
            assertThat(vault.askedFor()).containsExactly("POST /v1/sys/leases/renew");
            assertThat(vault.asked().getFirst().body()).contains("database/creds/shop-app/1");
            assertThat(script.answerTo("(difference login/ends vault/read-clock) > 0:59:30")).isEqualTo("#(true)");
            vault.forgetWhatWasAsked();
            script.passTime(Duration.ofMinutes(39));
            assertThat(refresh()).isEqualTo("""
                    [#(false) "v-shop-1"]""");
            assertThat(vault.asked()).isEmpty();
        }

        @Test
        @DisplayName("replaces a login that has met its longest life before it ends, and says so")
        void replacesLogin() {
            vault.letLoginsLast(Duration.ofHours(1), Duration.ofHours(1));
            script.answerTo("login: vault/issue-login session {shop-app}");
            vault.forgetWhatWasAsked();
            script.passTime(Duration.ofMinutes(41));
            assertThat(refresh()).isEqualTo("""
                    [#(true) "v-shop-3"]""");
            assertThat(vault.askedFor()).containsExactly(
                    "POST /v1/sys/leases/renew", "GET /v1/database/creds/shop-app");
            vault.forgetWhatWasAsked();
            assertThat(refresh()).startsWith("[#(false)");
            assertThat(vault.asked()).isEmpty();
        }

        @Test
        @DisplayName("replaces one whose lease ended while nobody asked")
        void replacesEndedLogin() {
            script.passTime(Duration.ofHours(5));
            assertThat(refresh()).isEqualTo("""
                    [#(true) "v-shop-2"]""");
        }

        @Test
        @DisplayName("replaces one whose session has signed in again, as its lease ends with the old token")
        void replacesLoginOfAnOldToken() {
            vault.letAppRoleTokensLast(Duration.ofMinutes(20), Duration.ofMinutes(20));
            script.openWithAppRole();
            script.answerTo("login: vault/issue-login session {shop-app}");
            vault.forgetWhatWasAsked();
            script.passTime(Duration.ofMinutes(15));
            assertThat(refresh()).isEqualTo("""
                    [#(true) "v-shop-3"]""");
            assertThat(vault.askedFor()).containsExactly("POST /v1/auth/token/renew-self",
                    "POST /v1/auth/approle/login", "GET /v1/database/creds/shop-app");
            script.passTime(Duration.ofMinutes(10));
            assertThat(refresh()).startsWith("[#(false)");
        }

        @Test
        @DisplayName("an error leaves the login as it was, and the next call tries again")
        void keepsLoginAfterFailure() {
            script.passTime(Duration.ofMinutes(41));
            vault.replyTo("sys/leases/renew", 503, """
                    {"errors":["Vault is sealed"]}""");
            vault.replyTo("database/creds/shop-app", 503, """
                    {"errors":["Vault is sealed"]}""");
            assertThat(script.failureOf("vault/refresh-login session login")).contains("[VAULT] 503 Vault is sealed");
            assertThat(script.answerTo("login/user")).isEqualTo("v-shop-1");
            vault.replyAsUsualTo("sys/leases/renew");
            assertThat(refresh()).isEqualTo("""
                    [#(false) "v-shop-1"]""");
        }
    }
}
