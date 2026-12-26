package dev.jebol.devtools.app;

import dev.jebol.adapter.cli.JebolLauncher;

import java.awt.GraphicsEnvironment;
import javax.swing.JOptionPane;

public final class DevtoolsAppLauncher {

    private static final String WINDOW = "dev.jebol.devtools.app.DevtoolsWindow";
    private static final String ALONE = "jebol-devtools-app.jar runs with jebol-devtools.jar beside it, in the same folder.";
    private static final int REFUSED = 1;

    private DevtoolsAppLauncher() {
    }

    public static void main(String[] arguments) throws Throwable {
        try {
            JebolLauncher.start(WINDOW, arguments);
        } catch (NoClassDefFoundError alone) {
            System.err.println(ALONE);
            if (!GraphicsEnvironment.isHeadless()) {
                JOptionPane.showMessageDialog(null, ALONE, "JEBOL Devtools", JOptionPane.ERROR_MESSAGE);
            }
            System.exit(REFUSED);
        }
    }
}
