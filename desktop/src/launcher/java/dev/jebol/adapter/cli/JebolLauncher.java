package dev.jebol.adapter.cli;

import java.lang.reflect.InvocationTargetException;
import java.util.Optional;

public final class JebolLauncher {

    private static final String JAVA_VERSION_PROPERTY = "java.specification.version";
    private static final String CONSOLE = "dev.jebol.adapter.cli.Repl";
    private static final int REFUSED = 1;

    private JebolLauncher() {
    }

    public static void main(String[] arguments) throws Throwable {
        start(CONSOLE, arguments);
    }

    public static void start(String mainClass, String[] arguments) throws Throwable {
        Optional<String> refusal = new JavaVersionCheck(JavaRequired.VERSION)
                .refusalFor(System.getProperty(JAVA_VERSION_PROPERTY));
        if (refusal.isPresent()) {
            System.err.println(refusal.get());
            System.exit(REFUSED);
        }
        try {
            Class.forName(mainClass).getDeclaredMethod("main", String[].class).invoke(null, (Object) arguments);
        } catch (InvocationTargetException failedInside) {
            throw failedInside.getCause();
        }
    }
}
