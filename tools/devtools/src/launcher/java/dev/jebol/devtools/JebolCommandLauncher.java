package dev.jebol.devtools;

import dev.jebol.adapter.cli.JebolLauncher;

public final class JebolCommandLauncher {

    private static final String COMMAND = "dev.jebol.devtools.JebolCommand";

    private JebolCommandLauncher() {
    }

    public static void main(String[] arguments) throws Throwable {
        JebolLauncher.start(COMMAND, arguments);
    }
}
