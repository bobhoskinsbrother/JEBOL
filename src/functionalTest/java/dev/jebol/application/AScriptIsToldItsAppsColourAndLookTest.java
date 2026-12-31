package dev.jebol.application;

import dev.jebol.domain.host.DeclaredApp;
import dev.jebol.domain.host.GuiLook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;

class AScriptIsToldItsAppsColourAndLookTest {

    private final Interpreter interpreter = AnInterpreter.create();

    private String answerTo(String source) {
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("a script run with no app has no colour, and the material look")
    void noAppHasNoColourAndMaterial() {
        assertThat(answerTo("none? system/options/app-colour")).isEqualTo("#(true)");
        assertThat(answerTo("system/options/app-look")).isEqualTo("material");
    }

    @Test
    @DisplayName("an app's colour reaches the script as a tuple, and its look as a word")
    void anAppsColourAndLookReachTheScript() {
        interpreter.declareApp(new DeclaredApp(OptionalInt.of(0x0078D7), GuiLook.R3_2010));

        assertThat(answerTo("system/options/app-colour")).isEqualTo("0.120.215");
        assertThat(answerTo("system/options/app-look")).isEqualTo("r3-2010");
    }

    @Test
    @DisplayName("an app with a colour and no look of its own has the material look")
    void aColourAloneKeepsMaterial() {
        interpreter.declareApp(new DeclaredApp(OptionalInt.of(0x6750A4), GuiLook.MATERIAL));

        assertThat(answerTo("reduce [system/options/app-colour system/options/app-look]"))
                .isEqualTo("[103.80.164 material]");
    }

    @Test
    @DisplayName("the look is each look's word: material, material-dark, material-auto and r3-2010, nothing else")
    void theLooksAreFourWords() {
        assertThat(GuiLook.fromWord("material")).contains(GuiLook.MATERIAL);
        assertThat(GuiLook.fromWord("material-dark")).contains(GuiLook.MATERIAL_DARK);
        assertThat(GuiLook.fromWord("material-auto")).contains(GuiLook.MATERIAL_AUTO);
        assertThat(GuiLook.fromWord("r3-2010")).contains(GuiLook.R3_2010);
        assertThat(GuiLook.fromWord("gold")).isEmpty();
    }
}
