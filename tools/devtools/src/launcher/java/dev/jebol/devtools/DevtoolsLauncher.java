package dev.jebol.devtools;

import dev.jebol.adapter.cli.JebolLauncher;

public final class DevtoolsLauncher {

    private static final String COMMAND = "dev.jebol.devtools.DevtoolsCommand";

    private DevtoolsLauncher() {
    }

    public static void main(String[] arguments) throws Throwable {
        JebolLauncher.start(COMMAND, arguments);
    }
}
