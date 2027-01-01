package dev.jebol.dev;

import java.util.function.Consumer;
import java.util.function.IntSupplier;

record ReportedRun(IntSupplier run, Consumer<String> say) {

    private static final int FAILED = 1;

    int runToEnd() {
        try {
            return run.getAsInt();
        } catch (RuntimeException | Error fault) {
            say.accept("The app was ended by a fault in JEBOL: " + fault + "\n");
            return FAILED;
        }
    }
}
