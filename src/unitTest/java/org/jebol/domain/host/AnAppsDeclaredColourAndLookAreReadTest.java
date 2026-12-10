package org.jebol.domain.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;

class AnAppsDeclaredColourAndLookAreReadTest {

    @Test
    @DisplayName("a colour written as a tuple of three parts is that colour")
    void aThreePartTupleIsAColour() {
        assertThat(DeclaredApp.colourFromTuple("0.120.215")).hasValue(0x0078D7);
        assertThat(DeclaredApp.colourFromTuple("255.255.255")).hasValue(0xFFFFFF);
        assertThat(DeclaredApp.colourFromTuple("0.0.0")).hasValue(0);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"", "0.120", "0.120.215.0", "256.0.0", "0.120.x", "blue", "#0078D7", "-1.0.0"})
    @DisplayName("anything but a tuple of three parts, each 0 to 255, is no colour")
    void anythingElseIsNoColour(String written) {
        assertThat(DeclaredApp.colourFromTuple(written)).isEmpty();
    }

    @Test
    @DisplayName("an app that writes neither has no colour and the material look")
    void neitherIsNoneAndMaterial() {
        assertThat(DeclaredApp.fromWritten(null, null)).isEqualTo(DeclaredApp.NONE);
        assertThat(DeclaredApp.NONE).isEqualTo(new DeclaredApp(OptionalInt.empty(), GuiLook.MATERIAL));
    }

    @Test
    @DisplayName("an app's look is r3-2010 or material, and an unknown word is material")
    void theLookIsOneOfTwo() {
        assertThat(DeclaredApp.fromWritten(null, "r3-2010").look()).isEqualTo(GuiLook.R3_2010);
        assertThat(DeclaredApp.fromWritten(null, "material").look()).isEqualTo(GuiLook.MATERIAL);
        assertThat(DeclaredApp.fromWritten(null, "gold").look()).isEqualTo(GuiLook.MATERIAL);
    }
}
