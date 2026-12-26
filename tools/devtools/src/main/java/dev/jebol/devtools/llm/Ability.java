package dev.jebol.devtools.llm;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public enum Ability {
    RUN("run", "running the app"),
    DEBUG("debug", "debugging it"),
    CODE("code", "running code"),
    USE("use", "using its windows"),
    TEST("test", "running its tests"),
    PACKAGE("package", "making and packaging apps");

    private final String word;
    private final String description;

    Ability(String word, String description) {
        this.word = word;
        this.description = description;
    }

    public String word() {
        return word;
    }

    public String describe() {
        return description;
    }

    public static Optional<Ability> named(String word) {
        return Arrays.stream(values()).filter(each -> each.word.equals(word)).findFirst();
    }

    public static List<String> words() {
        return Arrays.stream(values()).map(Ability::word).toList();
    }
}
