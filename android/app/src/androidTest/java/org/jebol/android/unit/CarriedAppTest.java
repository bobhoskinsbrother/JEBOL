package org.jebol.android.unit;

import org.jebol.android.CarriedApp;
import org.jebol.domain.host.DeclaredApp;
import org.jebol.domain.host.GuiLook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;

class CarriedAppTest {

    @Test
    @DisplayName("the carried app.json's colour and look are the app's, for the GUI")
    void theColourAndLookAreRead() {
        CarriedApp app = CarriedApp.parse("""
                {"files":["main.reb"],"colour":"0.120.215","look":"r3-2010","entry":"main.reb"}""");

        assertThat(app.files()).isEqualTo(List.of("main.reb"));
        assertThat(app.entry()).isEqualTo("main.reb");
        assertThat(app.declared()).isEqualTo(new DeclaredApp(OptionalInt.of(0x0078D7), GuiLook.R3_2010));
    }

    @Test
    @DisplayName("an app.json with neither gives no colour and the material look")
    void neitherIsNoneAndMaterial() {
        CarriedApp app = CarriedApp.parse("""
                {"files":[],"entry":"main.reb"}""");

        assertThat(app.declared()).isEqualTo(DeclaredApp.NONE);
    }
}
