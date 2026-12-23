package org.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OnlyHttpsAndThisMachinesHttpNameAScriptTest {

    @ParameterizedTest
    @ValueSource(strings = {"https://example.test/main.reb", "HTTPS://example.test/main.reb",
            "http://localhost/main.reb", "http://localhost:4400/main.reb", "HTTP://LocalHost:4400",
            "http://127.0.0.1:4400/main.reb", "http://127.9.8.7/main.reb", "http://[::1]:4400/main.reb"})
    @DisplayName("a script's url is an https one, or an http one on this machine")
    void isAScriptsUrl(String written) {
        assertThat(ScriptUrl.isOne(written)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"main.reb", "/http://localhost/main.reb", "", "file:///main.reb", "ftp://localhost/main.reb"})
    @DisplayName("a path is not one")
    void isAPath(String written) {
        assertThat(ScriptUrl.isOne(written)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://example.test/main.reb", "http://localhost.example.test/main.reb",
            "http://localhost@example.test/main.reb", "http://127.0.0.1.example.test/", "http://127.0.0.1@example.test/",
            "http://localhost:80@example.test/", "http://localhost\\@example.test/", "http://localhost#@example.test/",
            "http://localhost?@example.test/", "http://1270.0.0.1/", "http://128.0.0.1/", "http://10.0.0.1/main.reb",
            "http://[::2]/main.reb", "http://127.1/main.reb", "http://", "http:///main.reb"})
    @DisplayName("an http one anywhere else is refused, however like this machine it is made to look")
    void refusesAnotherMachines(String written) {
        assertThatThrownBy(() -> ScriptUrl.isOne(written))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("https");
    }
}
