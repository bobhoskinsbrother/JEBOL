package dev.jebol.domain.eval;

import dev.jebol.application.AnInterpreter;
import dev.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class SteppingRefusesAGobFromTheSourceTest {

    @ParameterizedTest(name = "{0} g is refused")
    @DisplayName("++ and -- step a series, and a gob is none")
    @ValueSource(strings = {"++", "--"})
    void refusesAGob(String step) {
        assertThat(Molder.mold(AnInterpreter.create()
                .run("g: make gob! [] e: try [" + step + " g] reduce [e/id e/arg1]").value()))
                .isEqualTo("[invalid-arg g]");
    }
}
