package org.jebol.dev;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OneSimulatorIsChosenTest {

    private static final String PRO = "65959C81-1355-415B-8D85-698F6F5E1C74";
    private static final String PAD = "A0B0D077-9EC8-49AE-AE83-A764E30EAD1F";
    private static final String NONE = """
            == Devices ==
            -- iOS 27.2 --
            """;
    private static final String ONE = """
            == Devices ==
            -- iOS 26.4 --
            -- iOS 27.2 --
                iPhone 17 Pro (65959C81-1355-415B-8D85-698F6F5E1C74) (Booted)\s
            """;
    private static final String TWO = """
            == Devices ==
            -- iOS 27.2 --
                iPhone 17 Pro (65959C81-1355-415B-8D85-698F6F5E1C74) (Booted)\s
                iPad Air (11-inch) (A0B0D077-9EC8-49AE-AE83-A764E30EAD1F) (Booted)\s
            """;

    private static OpenSimulator choose(String listed) {
        return OpenSimulator.choose(listed, Optional.empty());
    }

    private static OpenSimulator choose(String listed, String named) {
        return OpenSimulator.choose(listed, Optional.of(named));
    }

    @Test
    @DisplayName("the only simulator open is the one, known by its identifier and its name")
    void choosesTheOnlyOne() {
        assertThat(choose(ONE)).isEqualTo(new OpenSimulator(PRO, "iPhone 17 Pro"));
    }

    @Test
    @DisplayName("of several, the one named is chosen, by its name or its identifier")
    void choosesTheOneNamed() {
        OpenSimulator pad = new OpenSimulator(PAD, "iPad Air (11-inch)");

        assertThat(choose(TWO, "iPad Air (11-inch)")).isEqualTo(pad);
        assertThat(choose(TWO, PAD)).isEqualTo(pad);
    }

    @Test
    @DisplayName("of several with none named, each is said, and how to name one")
    void refusesToGuess() {
        assertThatThrownBy(() -> choose(TWO)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("iPhone 17 Pro").hasMessageContaining("iPad Air (11-inch)")
                .hasMessageContaining("--device");
    }

    @Test
    @DisplayName("with none open it says how to open one, and with a name that is not there, which are")
    void refusesWhatIsNotThere() {
        assertThatThrownBy(() -> choose(NONE)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no simulator is open").hasMessageContaining("Xcode");
        assertThatThrownBy(() -> choose(ONE, "iPhone 5")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("iPhone 5 is not open").hasMessageContaining("iPhone 17 Pro");
    }
}
