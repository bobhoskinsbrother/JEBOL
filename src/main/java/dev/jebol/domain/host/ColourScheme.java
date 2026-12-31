package dev.jebol.domain.host;

public enum ColourScheme {

    LIGHT("light"),
    DARK("dark");

    private final String word;

    ColourScheme(String word) {
        this.word = word;
    }

    public String word() {
        return word;
    }

    public static ColourScheme fromDarkness(boolean isDark) {
        return isDark ? DARK : LIGHT;
    }
}
