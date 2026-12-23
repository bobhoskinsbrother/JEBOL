package org.jebol.extension.postgres;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PostgresAddressTest {

    @Test
    @DisplayName("a whole url gives every part")
    void readsWholeUrl() {
        PostgresAddress address = PostgresAddress.parse("postgres://ann:secret@db.test:6543/shop");

        assertThat(address.user()).isEqualTo("ann");
        assertThat(address.password()).isEqualTo("secret");
        assertThat(address.host()).isEqualTo("db.test");
        assertThat(address.port()).isEqualTo(6543);
        assertThat(address.database()).isEqualTo("shop");
    }

    @Test
    @DisplayName("a host alone is the scheme's defaults")
    void fillsInTheDefaults() {
        PostgresAddress address = PostgresAddress.parse("postgres://localhost");

        assertThat(address.user()).isEqualTo("postgres");
        assertThat(address.password()).isEqualTo("postgres");
        assertThat(address.port()).isEqualTo(5432);
        assertThat(address.database()).isEqualTo("postgres");
        assertThat(address.tls()).isEqualTo(TlsMode.DISABLE);
        assertThat(address.connectLimit()).isEqualTo(Duration.ofSeconds(10));
        assertThat(address.queryLimit()).isEmpty();
        assertThat(address.applicationName()).isEmpty();
        assertThat(address.searchPath()).isEmpty();
        assertThat(address.signInsAllowed(true)).isEqualTo("scram-sha-256,md5,password,none");
    }

    @ParameterizedTest
    @CsvSource({
            "postgres://ann@h, ann",
            "postgres://ann@h/shop, shop",
            "postgres://ann@h/shop?database=till, till",
            "postgres://ann@h?database=till, till",
    })
    @DisplayName("the database is the option, then the path, then the user")
    void choosesDatabase(String url, String database) {
        assertThat(PostgresAddress.parse(url).database()).isEqualTo(database);
    }

    @Test
    @DisplayName("percent escapes are read in the user, password, database and options")
    void readsPercentEscapes() {
        PostgresAddress address = PostgresAddress.parse(
                "postgres://a%40b:p%3A%2Fw@h/my%20shop?application_name=caf%C3%A9");

        assertThat(address.user()).isEqualTo("a@b");
        assertThat(address.password()).isEqualTo("p:/w");
        assertThat(address.database()).isEqualTo("my shop");
        assertThat(address.applicationName()).isEqualTo(Optional.of("café"));
    }

    @Test
    @DisplayName("a raw @ in the password belongs to the password")
    void splitsAtTheLastAt() {
        PostgresAddress address = PostgresAddress.parse("postgres://ann:p@ss@h/shop");

        assertThat(address.password()).isEqualTo("p@ss");
        assertThat(address.host()).isEqualTo("h");
    }

    @ParameterizedTest
    @CsvSource({
            "connect-timeout, query-timeout, application-name, search-path",
            "connect_timeout, query_timeout, application_name, search_path",
    })
    @DisplayName("options are read in both spellings")
    void readsBothSpellings(String connect, String query, String name, String path) {
        PostgresAddress address = PostgresAddress.parse("postgres://h?%s=3&%s=7&%s=till&%s=sales"
                .formatted(connect, query, name, path));

        assertThat(address.connectLimit()).isEqualTo(Duration.ofSeconds(3));
        assertThat(address.queryLimit()).isEqualTo(Optional.of(Duration.ofSeconds(7)));
        assertThat(address.applicationName()).isEqualTo(Optional.of("till"));
        assertThat(address.searchPath()).isEqualTo(Optional.of("sales"));
    }

    @ParameterizedTest
    @CsvSource({"disable, DISABLE", "prefer, PREFER", "require, REQUIRE", "REQUIRE, REQUIRE", "'', DISABLE"})
    @DisplayName("sslmode is disable, prefer or require, in any case")
    void readsTlsMode(String written, TlsMode mode) {
        assertThat(PostgresAddress.parse("postgres://h?sslmode=" + written).tls()).isEqualTo(mode);
    }

    @ParameterizedTest
    @ValueSource(strings = {"verify-full", "verify-ca", "allow", "requires"})
    @DisplayName("any other sslmode is refused, so a misspelling never sends a password in the clear")
    void refusesUnknownTlsMode(String mode) {
        assertThatThrownBy(() -> PostgresAddress.parse("postgres://h?sslmode=" + mode))
                .hasMessage("[POSTGRES] 08001 sslmode is disable, prefer or require");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "scram|scram-sha-256,none",
            "md5|md5,none",
            "scram,cleartext|scram-sha-256,password,none",
            "scarm|none",
            "''|scram-sha-256,md5,password,none",
    })
    @DisplayName("auth lists the sign-ins the server may ask for")
    void limitsSignIns(String auth, String allowed) {
        assertThat(PostgresAddress.parse("postgres://h?auth=" + auth).signInsAllowed(true)).isEqualTo(allowed);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "db.example|scram-sha-256,md5,none",
            "db.example?auth=cleartext|password,none",
            "db.example?auth=scram|scram-sha-256,none",
            "127.0.0.1.example|scram-sha-256,md5,none",
            "127.0.0.1|scram-sha-256,md5,password,none",
            "LOCALHOST|scram-sha-256,md5,password,none",
    })
    @DisplayName("without TLS a clear password is allowed only by name, or on this machine")
    void limitsSignInsInTheClear(String host, String allowed) {
        assertThat(PostgresAddress.parse("postgres://" + host).signInsAllowed(false)).isEqualTo(allowed);
    }

    @Test
    @DisplayName("an option it does not know is ignored, as the scheme ignores it")
    void ignoresUnknownOptions() {
        assertThat(PostgresAddress.parse("postgres://h?colour=blue&plain").host()).isEqualTo("h");
    }

    @ParameterizedTest
    @CsvSource({
            "postgres://ann:secret@h:1/shop?row=map, postgres://ann@h:1/shop?row=map",
            "postgres://ann:p@ss@h, postgres://ann@h",
            "postgres://ann@h, postgres://ann@h",
            "postgres://h/a:b@c, postgres://h/a:b@c",
    })
    @DisplayName("the url without its password is otherwise as written")
    void hidesPassword(String url, String shown) {
        assertThat(PostgresAddress.withoutPassword(url)).isEqualTo(shown);
        assertThat(PostgresAddress.parse(url).toString()).doesNotContain("secret").doesNotContain("p@ss");
    }

    @ParameterizedTest
    @ValueSource(strings = {"postgres://", "postgres://ann@/shop", "postgres://h:port", "postgres://h:0",
            "postgres://h:65536", "http://h"})
    @DisplayName("a url without a usable host and port is refused")
    void refusesUnusableUrl(String url) {
        assertThatThrownBy(() -> PostgresAddress.parse(url))
                .isInstanceOf(PostgresFailure.class).hasMessageStartingWith("[POSTGRES] 08001 ");
    }

    @Test
    @DisplayName("a schema in search_path is quoted only when its name needs it")
    void quotesSchemas() {
        assertThat(PostgresAddress.parse("postgres://h?search_path=sales,%20public").searchPath())
                .contains("sales, public");
        assertThat(PostgresAddress.parse("postgres://h?search_path=my%20shop,a%22b").searchPath())
                .map(path -> path.replace('"', '|')).contains("|my shop|, |a||b|");
        assertThat(PostgresAddress.parse("postgres://h?search_path=,").searchPath()).isEmpty();
    }
}
