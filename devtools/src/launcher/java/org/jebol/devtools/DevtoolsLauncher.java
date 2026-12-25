package org.jebol.devtools;

import org.jebol.adapter.cli.JebolLauncher;

public final class DevtoolsLauncher {

    private static final String COMMAND = "org.jebol.devtools.DevtoolsCommand";

    private DevtoolsLauncher() {
    }

    public static void main(String[] arguments) throws Throwable {
        JebolLauncher.start(COMMAND, arguments);
    }
}
