package dev.jebol.dev;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OnePhoneIsChosenTest {

    private static final String NONE = """
            List of devices attached

            """;
    private static final String ONE = """
            List of devices attached
            1A2B3C4D       device usb:1-2 product:oriole model:Pixel_6 device:oriole transport_id:3

            """;
    private static final String THREE = """
            * daemon started successfully
            List of devices attached
            1A2B3C4D       device usb:1-2 product:oriole model:Pixel_6 device:oriole transport_id:3
            emulator-5584  device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 device:emu64x transport_id:4
            9Z8Y7X         unauthorized usb:1-3 transport_id:5

            """;

    private static AttachedPhone choose(String listed) {
        return AttachedPhone.choose(listed, Optional.empty());
    }

    private static AttachedPhone choose(String listed, String named) {
        return AttachedPhone.choose(listed, Optional.of(named));
    }

    @Test
    @DisplayName("the only phone attached is the one, known by its serial number and its model")
    void choosesTheOnlyOne() {
        assertThat(choose(ONE)).isEqualTo(new AttachedPhone("1A2B3C4D", "Pixel 6"));
    }

    @Test
    @DisplayName("of several, the one named is chosen")
    void choosesTheOneNamed() {
        assertThat(choose(THREE, "emulator-5584"))
                .isEqualTo(new AttachedPhone("emulator-5584", "sdk gphone64 x86 64"));
    }

    @Test
    @DisplayName("of several with none named, each is said with its model, and how to name one")
    void refusesToGuess() {
        assertThatThrownBy(() -> choose(THREE)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1A2B3C4D (Pixel 6)")
                .hasMessageContaining("emulator-5584 (sdk gphone64 x86 64)")
                .hasMessageContaining("--device");
    }

    @Test
    @DisplayName("with none attached, and with a serial number that is not there, it says so")
    void refusesWhatIsNotThere() {
        assertThatThrownBy(() -> choose(NONE)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no phone is attached");
        assertThatThrownBy(() -> choose(ONE, "5E6F")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("5E6F is not attached").hasMessageContaining("1A2B3C4D (Pixel 6)");
    }

    @Test
    @DisplayName("a phone that has not allowed this computer is never chosen, and its owner is told to accept the prompt on it")
    void refusesOneThatHasNotAllowedThisComputer() {
        String notAllowed = """
                List of devices attached
                9Z8Y7X         unauthorized usb:1-3 transport_id:5
                """;

        assertThatThrownBy(() -> choose(notAllowed)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("9Z8Y7X has not allowed this computer").hasMessageContaining("prompt");
        assertThatThrownBy(() -> choose(THREE, "9Z8Y7X")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("9Z8Y7X has not allowed this computer");
    }
}
