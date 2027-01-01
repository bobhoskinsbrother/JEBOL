package dev.jebol.devtools;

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
    private static final String TYPED = "-Djebol.started=typed ";
    private static final String STARTED_FROM_A_MENU = "";

    private StartScript() {
    }

    static String besideTheApp(AppDeclaration declaration) {
        String chooseArguments = """
                if [ "$(uname)" = Darwin ]; then
                    set -- %s %s "-Xdock:icon=$here/%s" %s "$@"
                else
                    set -- %s "$@"
                fi""".formatted(PackageMac.MAC_GESTURES_EXPORTED, quote("-Xdock:name=" + declaration.title()),
                DesktopPackage.APP_ICON_FILE, DesktopPackage.MAIN_CLASS, DesktopPackage.MAIN_CLASS);
        return write(declaration, OWN_FOLDER, chooseArguments, JAVA_OF_ITS_CALLER, TYPED);
    }

    static String typedOnLinux(AppDeclaration declaration, String installed) {
        return write(declaration, installed, startMainClass(), JAVA_OF_UBUNTU, TYPED);
    }

    static String fromLinuxMenu(AppDeclaration declaration, String installed) {
        return write(declaration, installed, startMainClass(), JAVA_OF_UBUNTU, STARTED_FROM_A_MENU);
    }

    private static String startMainClass() {
        return """
                set -- %s "$@"
                """.formatted(DesktopPackage.MAIN_CLASS).stripTrailing();
    }

    private static String write(AppDeclaration declaration, String folder, String chooseArguments, String findJava,
                                String started) {
        String properties = LaunchProperties.list(declaration).stream().map(StartScript::quoteWithFolder)
                .collect(Collectors.joining(" \\\n    "));
        return """
                #!/bin/sh
                here=%s
                %s
                %s
                exec "$java" %s\\
                    %s \\
                    -cp "$here/*" "$@"
                """.formatted(folder, chooseArguments, findJava, started, properties);
    }

    private static String quoteWithFolder(String property) {
        return quote(property).replace(LaunchProperties.APP_FOLDER, """
                '"$here"'""");
    }

    private static String quote(String text) {
        return "'" + text.replace("'", "'\\''") + "'";
    }
}
