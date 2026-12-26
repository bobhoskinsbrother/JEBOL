package dev.jebol.dev;

import dev.jebol.adapter.cli.JebolLauncher;

public final class DevLauncher {

    private static final String TOOLS = "dev.jebol.dev.DevTools";
    private static final int REFUSED = 1;

    private DevLauncher() {
    }

    public static void main(String[] arguments) throws Throwable {
        try {
            JebolLauncher.start(TOOLS, arguments);
        } catch (NoClassDefFoundError alone) {
            System.err.println("jebol-dev.jar runs with jebol-full.jar beside it, in the same folder.");
            System.exit(REFUSED);
        }
    }
}
