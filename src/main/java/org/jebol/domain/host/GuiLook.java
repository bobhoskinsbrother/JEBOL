package org.jebol.domain.host;

import java.util.Arrays;
import java.util.Optional;

public enum GuiLook {
    MATERIAL("material"),
    R3_2010("r3-2010");

    private final String word;

    GuiLook(String word) {
        this.word = word;
    }

    public String word() {
        return word;
    }

    public static Optional<GuiLook> fromWord(String word) {
        return Arrays.stream(values()).filter(look -> look.word.equals(word)).findFirst();
    }
}
