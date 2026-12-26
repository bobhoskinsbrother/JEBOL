package dev.jebol.devtools;

import java.util.Locale;

public enum Platform {
    WEB("the web", Machine.ANY),
    ANDROID("Android", Machine.ANY),
    IOS("iOS", Machine.MAC),
    LINUX("Linux", Machine.LINUX),
    MACOS("macOS", Machine.MAC),
    WINDOWS("Windows", Machine.WINDOWS);

    public enum Machine {
        ANY("any machine"),
        LINUX("Linux"),
        MAC("macOS"),
        WINDOWS("Windows");

        private final String named;

        Machine(String named) {
            this.named = named;
        }

        public String named() {
            return named;
        }

        public static Machine runningHere(String systemName) {
            String system = systemName.toLowerCase(Locale.ROOT);
            if (system.startsWith("windows")) {
                return WINDOWS;
            }
            if (system.startsWith("mac")) {
                return MAC;
            }
            return LINUX;
        }
    }

    private final String named;
    private final Machine buildsOn;

    Platform(String named, Machine buildsOn) {
        this.named = named;
        this.buildsOn = buildsOn;
    }

    public static Platform inFolder(String folder) {
        return valueOf(folder.toUpperCase(Locale.ROOT));
    }

    public String named() {
        return named;
    }

    public String folder() {
        return name().toLowerCase(Locale.ROOT);
    }

    public Machine buildsOn() {
        return buildsOn;
    }

    public boolean canBuildOn(Machine machine) {
        return buildsOn == Machine.ANY || buildsOn == machine;
    }

    public static Platform runningHere() {
        return switch (Machine.runningHere(System.getProperty("os.name", ""))) {
            case WINDOWS -> WINDOWS;
            case MAC -> MACOS;
            case LINUX, ANY -> LINUX;
        };
    }
}
