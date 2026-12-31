package dev.jebol.devtools;

import java.util.stream.Collectors;

final class StartScript {

    private static final String OWN_FOLDER = """
            $(CDPATH= cd -- "$(dirname -- "$0")" && pwd)""";
    private static final String JAVA_OF_ITS_CALLER = """
            ${JAVA_HOME:?has to name a Java 25}/bin/java""";

    private StartScript() {
    }

    static String besideTheApp(AppDeclaration declaration) {
        return write(declaration, OWN_FOLDER, JAVA_OF_ITS_CALLER);
    }

    private static String write(AppDeclaration declaration, String folder, String java) {
        String properties = LaunchProperties.list(declaration).stream().map(StartScript::quoteWithFolder)
                .collect(Collectors.joining(" \\\n    "));
        return """
                #!/bin/sh
                here=%s
                if [ "$(uname)" = Darwin ]; then
                    set -- %s %s "-Xdock:icon=$here/%s" %s "$@"
                else
                    set -- %s "$@"
                fi
                exec "%s" \\
                    -Djebol.started=typed \\
                    %s \\
                    -cp "$here/*" "$@"
                """.formatted(folder, PackageMac.MAC_GESTURES_EXPORTED, quote("-Xdock:name=" + declaration.title()),
                DesktopPackage.APP_ICON_FILE, DesktopPackage.MAIN_CLASS, DesktopPackage.MAIN_CLASS, java, properties);
    }

    private static String quoteWithFolder(String property) {
        return quote(property).replace(LaunchProperties.APP_FOLDER, """
                '"$here"'""");
    }

    private static String quote(String text) {
        return "'" + text.replace("'", "'\\''") + "'";
    }
}
