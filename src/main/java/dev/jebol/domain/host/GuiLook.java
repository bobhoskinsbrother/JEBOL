package dev.jebol.domain.host;

import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;

public enum GuiLook {
    MATERIAL("material"),
    MATERIAL_DARK("material-dark"),
    MATERIAL_AUTO("material-auto"),
    R3_2010("r3-2010");

    private final String word;

    GuiLook(String word) {
        this.word = word;
    }

    public String word() {
        return word;
    }

    public static String listed() {
        return Arrays.stream(values()).map(GuiLook::word).collect(Collectors.joining(", "));
    }

    public static Optional<GuiLook> fromWord(String word) {
        return Arrays.stream(values()).filter(look -> look.word.equals(word)).findFirst();
    }
}
