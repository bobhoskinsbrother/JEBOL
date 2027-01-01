package dev.jebol.application;

import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class PackagedApp {

    public static final String DECLARATION = "app.reb";

    private static final String SEPARATOR = "/";
    private static final String TESTS = "tests";
    private static final Set<String> NOT_THE_APPS = Set.of(DECLARATION, TESTS, "build", ".gradle", "gradle",
            "gradlew", "gradlew.bat", "build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts",
            "gradle.properties", "local.properties", "android-signing.properties", "ios-signing.properties",
            "apt-signing.properties", ".git",
            ".gitignore", ".idea", ".jebol", ".mcp.json", ".kotlin", "web", "android", "ios", "linux", "macos", "windows");
    private static final List<String> KEY_ENDINGS =
            List.of(".jks", ".keystore", ".p12", ".pfx", ".p8", ".mobileprovision");
    private static final String PASSWORDS = ".env";
    private static final String BUILD_TOOLS = "jebol-devtools";

    private PackagedApp() {
    }

    public static boolean carries(String name) {
        int end = name.indexOf(SEPARATOR);
        return !NOT_THE_APPS.contains(end < 0 ? name : name.substring(0, end)) && !isBuildToolsJar(name)
                && !isSecret(name);
    }

    public static boolean isOfTests(String name) {
        return name.equals(TESTS) || name.startsWith(TESTS + SEPARATOR);
    }

    private static boolean isBuildToolsJar(String name) {
        return name.startsWith(BUILD_TOOLS) && name.endsWith(".jar");
    }

    public static boolean isSecret(String name) {
        String file = name.substring(name.lastIndexOf(SEPARATOR) + 1).toLowerCase(Locale.ROOT);
        return file.equals(PASSWORDS) || file.startsWith(PASSWORDS + ".")
                || KEY_ENDINGS.stream().anyMatch(file::endsWith);
    }
}
