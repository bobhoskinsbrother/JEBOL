package dev.jebol.devtools;

import java.util.List;
import java.util.stream.Collectors;

final class StartScript {

    private static final String OWN_FOLDER = """
            $(CDPATH= cd -- "$(dirname -- "$0")" && pwd)""";
    private static final String JAVA_OF_ITS_CALLER = """
            java=${JAVA_HOME:?has to name a Java %d}/bin/java""".formatted(JavaRequired.VERSION);
    private static final String JAVA_OF_UBUNTU = """
            for java in /usr/lib/jvm/java-%d-openjdk-*/bin/java; do
                [ -x "$java" ] && break
            done""".formatted(JavaRequired.VERSION);

    private StartScript() {
    }

    static String besideItsFiles(Launched launched) {
        String chooseArguments = """
                if [ "$(uname)" = Darwin ]; then
                    set -- %s %s "$@"
                else
                    set -- %s "$@"
                fi""".formatted(quoteAll(launched.optionsOnMac()), launched.mainClass(), launched.mainClass());
        return write(launched, OWN_FOLDER, chooseArguments, JAVA_OF_ITS_CALLER, launched.optionsWhenTyped());
    }

    static String typedOnLinux(Launched launched, String installed) {
        return write(launched, installed, startMainClass(launched), JAVA_OF_UBUNTU, launched.optionsWhenTyped());
    }

    static String fromLinuxMenu(Launched launched, String installed) {
        return write(launched, installed, startMainClass(launched), JAVA_OF_UBUNTU, List.of());
    }

    private static String startMainClass(Launched launched) {
        return """
                set -- %s "$@"
                """.formatted(launched.mainClass()).stripTrailing();
    }

    private static String write(Launched launched, String folder, String chooseArguments, String findJava,
                                List<String> startedWith) {
        String typed = startedWith.stream().map(option -> option + " ").collect(Collectors.joining());
        String options = launched.options().stream().map(StartScript::quoteWithFolder)
                .collect(Collectors.joining(" \\\n    "));
        return """
                #!/bin/sh
                here=%s
                %s
                %s
                exec "$java" %s\\
                    %s \\
                    -cp "$here/*" "$@"
                """.formatted(folder, chooseArguments, findJava, typed, options);
    }

    private static String quoteAll(List<String> options) {
        return options.stream().map(StartScript::quoteWithFolder).collect(Collectors.joining(" "));
    }

    private static String quoteWithFolder(String option) {
        return quote(option).replace(LaunchProperties.APP_FOLDER, """
                '"$here"'""");
    }

    private static String quote(String text) {
        return "'" + text.replace("'", "'\\''") + "'";
    }
}
